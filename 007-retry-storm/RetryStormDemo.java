import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Incident 007 repro: a retry storm keeps a 10-second blip down. Java 21+, no dependencies.
 *
 *   java RetryStormDemo.java
 *
 * A payment service handles 100 calls/s. Checkout sends 80 new payments/s.
 * From t=10 s to t=20 s the service slows down (capacity drops to 20 calls/s): a 10-second blip.
 * An overloaded service wastes work on calls that already timed out, so its useful throughput
 * falls further as offered load grows (congestion collapse).
 *
 *   Naive:  checkout retries a timeout 5 times instantly, and the gateway in front retries 3 times
 *           -> one click can become 15 calls.
 *   Fixed:  retry in ONE layer, 3 times, exponential backoff with jitter, a retry budget of 10%
 *           of new traffic, and a circuit breaker that stops retries while the failure rate is high.
 *
 * Deterministic: a 1-second tick simulation with a fixed random seed.
 */
public class RetryStormDemo {
    static final int SECONDS = 60, NEW_PER_SEC = 80, CAPACITY = 100, BLIP_CAPACITY = 20;
    static final int BLIP_START = 10, BLIP_END = 20;

    record Call(int attempt, int dueAt) {}

    interface Policy {
        /** Returns the tick to retry at, or -1 to give up. */
        int retryAt(Call failed, int now, Random rnd);
        default void tick(int newCalls, int failed, int offered) {}
        default boolean allowRetry() { return true; }
    }

    /** 5 client retries x 3 gateway retries, no delay. */
    static class Naive implements Policy {
        public int retryAt(Call c, int now, Random rnd) { return c.attempt() < 15 ? now + 1 : -1; }
    }

    /** One layer, 3 retries, backoff 1-2-4 s + jitter, 10% retry budget, circuit breaker. */
    static class Fixed implements Policy {
        double budget; int breakerOpenUntil = -1; int now;
        public void tick(int newCalls, int failed, int offered) {
            now++;
            budget = Math.min(budget + newCalls * 0.10, newCalls * 0.10 * 2);
            if (offered > 0 && failed * 2 > offered) breakerOpenUntil = now + 2;   // >50% failing: open 2 s
        }
        public boolean allowRetry() { return now >= breakerOpenUntil && budget >= 1; }
        public int retryAt(Call c, int t, Random rnd) {
            if (c.attempt() >= 3 || !allowRetry()) return -1;
            budget--;
            int backoff = 1 << (c.attempt() - 1);                 // 1, 2, 4 s
            return t + backoff + rnd.nextInt(backoff + 1);        // + jitter
        }
    }

    static void run(String name, Policy p) {
        Random rnd = new Random(7);
        List<Call> pending = new ArrayList<>();
        long totalCalls = 0, paid = 0, newTotal = 0;
        int recoveredAt = -1;
        StringBuilder timeline = new StringBuilder();
        for (int t = 0; t < SECONDS; t++) {
            List<Call> now = new ArrayList<>();
            for (int i = 0; i < NEW_PER_SEC; i++) now.add(new Call(1, t));
            newTotal += NEW_PER_SEC;
            List<Call> later = new ArrayList<>();
            for (Call c : pending) (c.dueAt() <= t ? now : later).add(c);
            pending = later;

            int offered = now.size();
            int cap = (t >= BLIP_START && t < BLIP_END) ? BLIP_CAPACITY : CAPACITY;
            // congestion collapse: past capacity, useful work shrinks as wasted work grows
            int good = offered <= cap ? offered : (int) (cap * (double) cap / offered);
            java.util.Collections.shuffle(now, rnd);
            int failed = 0;
            for (int i = 0; i < now.size(); i++) {
                Call c = now.get(i);
                if (i < good) { paid++; continue; }
                failed++;
                int at = p.retryAt(c, t, rnd);
                if (at >= 0) pending.add(new Call(c.attempt() + 1, at));
            }
            p.tick(NEW_PER_SEC, failed, offered);
            totalCalls += offered;
            double ok = 100.0 * good / offered;
            if (t >= BLIP_END && recoveredAt < 0 && ok >= 99) recoveredAt = t;
            if (t % 5 == 0 || t == BLIP_END)
                timeline.append(String.format("  t=%2ds  calls/s %5d  succeeded %5.1f%%%n", t, offered, ok));
        }
        System.out.printf("%s%n%s", name, timeline);
        System.out.printf("  -> %d payment calls for %d checkouts (%.1fx), %s%n%n", totalCalls, newTotal,
                (double) totalCalls / newTotal,
                recoveredAt < 0 ? "NEVER recovered after the blip ended at t=20s"
                                : "recovered at t=" + recoveredAt + "s (blip ended at t=20s)");
    }

    public static void main(String[] args) {
        System.out.printf("Payments: capacity %d calls/s, %d new checkouts/s, blip t=%d-%ds (capacity %d)%n%n",
                CAPACITY, NEW_PER_SEC, BLIP_START, BLIP_END, BLIP_CAPACITY);
        run("Naive: instant retries, 5 x 3 layers (the bug)", new Naive());
        run("Fixed: one layer, backoff + jitter, retry budget, circuit breaker", new Fixed());
    }
}
