import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Incident 004 repro: blocking inside synchronized pins virtual threads (Java 21-23).
 *
 *   java -Djdk.virtualThreadScheduler.parallelism=4 PinningDemo.java
 *
 * 200 checkout requests, each on its own virtual thread, each calling a slow price service
 * (200 ms) under its OWN lock, so there is no lock contention at all. The only difference
 * between the two runs is synchronized vs ReentrantLock.
 */
public class PinningDemo {
    static final int REQUESTS = 200;
    static final Duration SLOW_CALL = Duration.ofMillis(200);

    /** The incident: synchronized + a blocking call. */
    static class SynchronizedPriceClient {
        synchronized String fetch(int sku) throws InterruptedException {
            Thread.sleep(SLOW_CALL);                 // stands in for http.get(sku)
            return "price-" + sku;
        }
    }

    /** The fix: same code, ReentrantLock. */
    static class LockPriceClient {
        private final Lock lock = new ReentrantLock();
        String fetch(int sku) throws InterruptedException {
            lock.lock();
            try {
                Thread.sleep(SLOW_CALL);
                return "price-" + sku;
            } finally {
                lock.unlock();
            }
        }
    }

    interface Call { void run(int sku) throws Exception; }

    static long timeMillis(String label, Call call) {
        long start = System.nanoTime();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < REQUESTS; i++) {
                int sku = i;
                executor.submit(() -> { call.run(sku); return null; });
            }
        }                                            // close() waits for all tasks
        long ms = (System.nanoTime() - start) / 1_000_000;
        System.out.printf("%-14s %5d ms%n", label, ms);
        return ms;
    }

    public static void main(String[] args) {
        System.out.printf("Java %s, carrier threads: %s, %d requests x %d ms each%n",
            Runtime.version().feature(),
            System.getProperty("jdk.virtualThreadScheduler.parallelism", "default (= CPU cores)"),
            REQUESTS, SLOW_CALL.toMillis());

        var syncClients = new SynchronizedPriceClient[REQUESTS];
        var lockClients = new LockPriceClient[REQUESTS];
        for (int i = 0; i < REQUESTS; i++) {         // one client (one lock) per SKU: no contention
            syncClients[i] = new SynchronizedPriceClient();
            lockClients[i] = new LockPriceClient();
        }

        long pinned = timeMillis("synchronized", sku -> syncClients[sku].fetch(sku));
        long free = timeMillis("ReentrantLock", sku -> lockClients[sku].fetch(sku));
        System.out.printf("synchronized was %.1fx slower%n", (double) pinned / free);
    }
}
