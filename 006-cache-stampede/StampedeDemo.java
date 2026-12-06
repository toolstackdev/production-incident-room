import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Incident 006 repro: cache stampede. Java 21+, no dependencies.
 *
 *   java StampedeDemo.java
 *
 * A popular key ("top products") has just expired. 1,000 requests arrive at the same moment.
 * The "database" query takes 300 ms, and there are 10 connections (the HikariCP default). We count how many queries hit the database, the peak
 * number running at once, and the slowest response, for three strategies.
 */
public class StampedeDemo {
    static final int REQUESTS = 1_000;
    static final int POOL_SIZE = 10;            // HikariCP default maximumPoolSize
    static final int QUERY_MS = 300;

    /** A fake database that counts calls and concurrent queries. */
    static class Database {
        final AtomicInteger calls = new AtomicInteger();
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger peak = new AtomicInteger();
        final java.util.concurrent.Semaphore pool = new java.util.concurrent.Semaphore(POOL_SIZE);

        String heavyTopQuery() throws InterruptedException {
            calls.incrementAndGet();
            pool.acquire();                          // wait for a free connection
            peak.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                Thread.sleep(QUERY_MS);
                return "top-products@" + System.nanoTime();
            } finally {
                running.decrementAndGet();
                pool.release();
            }
        }
    }

    interface Cache { String get(Database db) throws Exception; }

    /** The bug: check the cache, miss, query. Every request that misses queries. */
    static class NaiveCache implements Cache {
        volatile String value;                       // expired: null
        public String get(Database db) throws Exception {
            String hit = value;
            if (hit != null) return hit;
            String fresh = db.heavyTopQuery();
            value = fresh;
            return fresh;
        }
    }

    /** Fix 1, single-flight: the first miss loads; everyone else waits for that same load. */
    static class SingleFlightCache implements Cache {
        volatile String value;
        static final java.util.concurrent.ExecutorService LOADER = Executors.newVirtualThreadPerTaskExecutor();
        final ConcurrentHashMap<String, CompletableFuture<String>> inFlight = new ConcurrentHashMap<>();
        public String get(Database db) throws Exception {
            String hit = value;
            if (hit != null) return hit;
            CompletableFuture<String> load = inFlight.computeIfAbsent("top", k ->
                CompletableFuture.supplyAsync(() -> {
                    try { String v = db.heavyTopQuery(); value = v; return v; }
                    catch (InterruptedException e) { throw new RuntimeException(e); }
                    finally { inFlight.remove("top"); }
                }, LOADER));
            return load.get();
        }
    }

    /** Fix 2, serve stale: the value is logically expired but still kept. One request rebuilds; the rest get the old value instantly. */
    static class StaleWhileRevalidateCache implements Cache {
        volatile String value = "top-products@previous";   // expired, but not deleted
        volatile boolean expired = true;
        final ReentrantLock rebuild = new ReentrantLock();
        public String get(Database db) throws Exception {
            if (!expired) return value;
            if (rebuild.tryLock()) {                         // exactly one rebuilder
                try {
                    if (expired) { value = db.heavyTopQuery(); expired = false; }
                } finally {
                    rebuild.unlock();
                }
            }
            return value;                                    // everyone else: stale copy, no DB hit
        }
    }

    static void run(String label, Cache cache) throws Exception {
        Database db = new Database();
        CountDownLatch go = new CountDownLatch(1);
        List<CompletableFuture<Long>> times = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < REQUESTS; i++) {
                times.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        go.await();                          // all requests arrive together
                        long t = System.nanoTime();
                        cache.get(db);
                        return (System.nanoTime() - t) / 1_000_000;
                    } catch (Exception e) { throw new RuntimeException(e); }
                }, executor));
            }
            go.countDown();
        }
        long slowest = times.stream().mapToLong(CompletableFuture::join).max().orElse(0);
        long waited = times.stream().mapToLong(CompletableFuture::join).filter(ms -> ms >= QUERY_MS / 2).count();
        System.out.printf("%-22s DB queries: %5d   peak running: %3d   requests that waited: %5d   slowest: %6d ms%n",
            label, db.calls.get(), db.peak.get(), waited, slowest);
    }

    public static void main(String[] args) throws Exception {
        System.out.printf("%d requests hit an expired key at once; query %d ms; %d DB connections%n%n",
            REQUESTS, QUERY_MS, POOL_SIZE);
        run("Naive (the bug)", new NaiveCache());
        run("Single-flight", new SingleFlightCache());
        run("Stale-while-revalidate", new StaleWhileRevalidateCache());
        System.exit(0);                              // stop the shared loader executor
    }
}
