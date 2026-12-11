import java.util.*;
import java.util.concurrent.*;

/**
 * Incident 011: a shared HashMap froze the app at 100% CPU.
 *
 *   java HashMapFreezeDemo.java          plain HashMap: a writer thread spins forever (usually trial 1)
 *   java HashMapFreezeDemo.java fixed    ConcurrentHashMap: 20 trials, 0 stuck
 *
 * Key.hashCode() is deliberately weak (64 buckets) so bins grow long and turn into trees,
 * which makes the race show up on every run instead of once a month under production load.
 */
public class HashMapFreezeDemo {
    record Key(int id) implements Comparable<Key> {
        public int compareTo(Key o) { return Integer.compare(id, o.id); }
        @Override public int hashCode() { return id % 64; }
    }

    public static void main(String[] args) throws Exception {
        boolean fixed = args.length > 0 && args[0].equals("fixed");
        int threads = 8, perThread = 20_000, trials = 20;
        int stuck = 0, lost = 0, crashed = 0;
        for (int trial = 1; trial <= trials; trial++) {
            Map<Key, Integer> map = fixed ? new ConcurrentHashMap<>() : new HashMap<>();
            List<Thread> writers = new ArrayList<>();
            List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
            for (int t = 0; t < threads; t++) {
                int base = t * perThread;
                Thread th = new Thread(() -> {
                    try { for (int i = 0; i < perThread; i++) map.put(new Key(base + i), i); }
                    catch (Throwable e) { errors.add(e); }
                }, "writer-" + t);
                th.setDaemon(true);   // a spinning writer must not keep the JVM alive
                writers.add(th);
            }
            writers.forEach(Thread::start);
            // healthy trials take well under 1 s; a slow laptop gets 15 s before we call it a hang
            long deadline = System.currentTimeMillis() + 15_000;
            for (Thread th : writers) th.join(Math.max(1, deadline - System.currentTimeMillis()));
            List<Thread> alive = writers.stream().filter(Thread::isAlive).toList();
            String result;
            if (!alive.isEmpty()) {
                stuck++;
                Thread s = alive.get(0);
                StackTraceElement[] st = s.getStackTrace();
                result = "STUCK: " + alive.size() + " writer(s) still " + s.getState() + " after 15 s\n"
                        + "          " + s.getName() + " at " + (st.length > 0 ? st[0] : "?");
            } else if (!errors.isEmpty()) {
                crashed++;
                result = "CRASH: " + errors.get(0);
            } else if (map.size() != threads * perThread) {
                lost++;
                result = "LOST " + (threads * perThread - map.size()) + " of " + threads * perThread + " entries";
            } else {
                result = "ok, " + map.size() + " entries";
            }
            System.out.printf("trial %2d: %s%n", trial, result);
            if (!alive.isEmpty()) break;
        }
        System.out.printf("%s: %d stuck, %d crashed, %d lost writes%n",
                fixed ? "ConcurrentHashMap" : "HashMap", stuck, crashed, lost);
        System.exit(0);
    }
}
