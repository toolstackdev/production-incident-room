import java.util.Random;

/**
 * LF01 repro: a self-repairing config cache that takes its own database down. Java 21+, no dependencies.
 *
 *   java FeedbackLoopDemo.java
 *
 * Models the mechanism in Facebook's own note on its Sept 23, 2010 outage ("More Details on Today's
 * Outage"): clients that see an invalid config value "fix" it with a database query, and a client that
 * gets a database error treats that as an invalid value and deletes the cache entry. The scale numbers
 * below are OURS (a 100 ms-tick simulation), not Facebook's.
 *
 * Timeline (same for both versions):
 *   t=5s   a config change writes a value that the validator considers invalid
 *   t=15s  engineers revert it: the source of truth is good again
 *   naive: t=40s the site is turned off for 5 s, then traffic ramps back 10%/s  (what Facebook had to do)
 *   fixed: no intervention
 */
public class FeedbackLoopDemo {
    static final int TICKS_PER_S = 10;
    static final int END_S = 70;
    static final int LOAD_PER_S = 200_000;          // user requests/s that read the hot config key
    static final int DB_CAPACITY_PER_S = 20_000;    // queries/s the DB cluster can answer
    static final int SERVERS = 500;                 // web servers (each runs the fixer)
    static final int BAD_WRITE_S = 5, REVERT_S = 15, OFF_S = 40, OFF_FOR_S = 5;

    enum Entry { VALID, INVALID, EMPTY }

    /** Overloaded databases don't plateau, they collapse: past capacity, goodput falls as load rises. */
    static int goodput(int offered, int capacity) {
        return offered <= capacity ? offered : (int) ((long) capacity * capacity / offered);
    }

    static boolean storeGood(int tick) {
        return tick < BAD_WRITE_S * TICKS_PER_S || tick >= REVERT_S * TICKS_PER_S;
    }

    record Second(int queries, int errors, int served, int load, String cache) {}

    /** The bug: every client repairs, and a DB error deletes the cache entry. */
    static Second[] naive() {
        Second[] out = new Second[END_S];
        Entry cache = Entry.VALID;
        int cap = DB_CAPACITY_PER_S / TICKS_PER_S;
        for (int s = 0; s < END_S; s++) {
            int q = 0, err = 0, ok = 0, load = 0;
            for (int k = 0; k < TICKS_PER_S; k++) {
                int tick = s * TICKS_PER_S + k;
                if (tick == BAD_WRITE_S * TICKS_PER_S) cache = Entry.INVALID;   // validator flags the new value
                double share = s < OFF_S ? 1 : s < OFF_S + OFF_FOR_S ? 0 : Math.min(1, 0.1 * (s - OFF_S - OFF_FOR_S + 1));
                int reqs = (int) (LOAD_PER_S / TICKS_PER_S * share);
                load += reqs;
                if (cache == Entry.VALID) { ok += reqs; continue; }
                int answered = goodput(reqs, cap);                 // every client tries to fix it
                int failed = reqs - answered;
                q += reqs; err += failed;
                if (storeGood(tick)) ok += answered;               // fetched a good value
                // Successes write the value back, but errors come back later (timeouts) and delete the key,
                // so any failed query in a tick leaves the entry EMPTY: the next tick everyone misses again.
                if (failed > 0) cache = Entry.EMPTY;
                else if (answered > 0) cache = storeGood(tick) ? Entry.VALID : Entry.INVALID;
            }
            out[s] = new Second(q, err, ok, load, cache.name());
        }
        return out;
    }

    /** The fix: single-flight per server, repair budget, circuit breaker with jittered backoff, serve last-known-good. */
    static Second[] fixed() {
        Second[] out = new Second[END_S];
        Random rnd = new Random(42);
        Entry cache = Entry.VALID;
        int cap = DB_CAPACITY_PER_S / TICKS_PER_S;
        int[] nextRepairTick = new int[SERVERS];       // budget: 1 repair/s per server, phases jittered
        int[] breakerOpenUntil = new int[SERVERS];
        int[] failures = new int[SERVERS];
        for (int i = 0; i < SERVERS; i++) nextRepairTick[i] = rnd.nextInt(TICKS_PER_S);
        for (int s = 0; s < END_S; s++) {
            int q = 0, err = 0, ok = 0, load = 0;
            for (int k = 0; k < TICKS_PER_S; k++) {
                int tick = s * TICKS_PER_S + k;
                if (tick == BAD_WRITE_S * TICKS_PER_S) cache = Entry.INVALID;
                int reqs = LOAD_PER_S / TICKS_PER_S;
                load += reqs;
                ok += reqs;                              // cache hit or last-known-good: users are always served
                if (cache == Entry.VALID) continue;
                int repairs = 0;                         // single-flight: at most one repair per server per tick
                for (int i = 0; i < SERVERS; i++)
                    if (tick >= nextRepairTick[i] && tick >= breakerOpenUntil[i]) repairs++;
                int answered = goodput(repairs, cap);
                q += repairs; err += repairs - answered;
                int done = 0;
                for (int i = 0; i < SERVERS; i++) {
                    if (tick < nextRepairTick[i] || tick < breakerOpenUntil[i]) continue;
                    nextRepairTick[i] = tick + TICKS_PER_S;
                    if (done++ < answered) {
                        failures[i] = 0;
                        if (storeGood(tick)) cache = Entry.VALID;  // good value: write it; bad value: reject, keep old
                    } else {                                       // error is NOT data: open breaker, keep the entry
                        int backoff = Math.min(8 * TICKS_PER_S, TICKS_PER_S << Math.min(3, failures[i]++));
                        breakerOpenUntil[i] = tick + backoff / 2 + rnd.nextInt(backoff / 2 + 1);
                    }
                }
            }
            out[s] = new Second(q, err, ok, load, cache.name());
        }
        return out;
    }

    static void report(String label, Second[] t) {
        System.out.println("== " + label);
        System.out.println("   t   user req/s   DB queries/s   DB errors/s   users served   cache");
        int peak = 0, failedUsers = 0, lastErr = -1;
        for (int s = 0; s < END_S; s++) {
            Second x = t[s];
            peak = Math.max(peak, x.queries());
            failedUsers += x.load() - x.served();
            if (x.errors() > 0) lastErr = s;
            if (s % 5 == 0 || s == BAD_WRITE_S + 1 || s == REVERT_S + 1 || s == OFF_S + OFF_FOR_S + 1)
                System.out.printf("%4ds %,12d %,14d %,13d %13s   %s%n", s, x.load(), x.queries(), x.errors(),
                    x.load() == 0 ? "site OFF" : 100L * x.served() / x.load() + "%", x.cache());
        }
        System.out.printf("   peak DB load: %,d queries/s (capacity %,d)   failed user requests: %,d   DB errors stop at: %s%n%n",
            peak, DB_CAPACITY_PER_S, failedUsers, lastErr < 0 ? "never had any" : "t=" + (lastErr + 1) + "s");
    }

    public static void main(String[] args) {
        System.out.printf("Hot config key read %,d times/s by %d servers; DB capacity %,d queries/s.%n", LOAD_PER_S, SERVERS, DB_CAPACITY_PER_S);
        System.out.printf("t=%ds bad config value written, t=%ds reverted.%n%n", BAD_WRITE_S, REVERT_S);
        report("Naive self-repair (the bug). At t=" + OFF_S + "s the site is turned off, then ramped back", naive());
        report("Single-flight + repair budget + circuit breaker + serve last-known-good", fixed());
    }
}
