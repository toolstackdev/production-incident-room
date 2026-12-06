import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Incident 005 repro: the check-then-act race behind the AWS us-east-1 outage (Oct 2025),
 * simplified. Our illustration, not AWS's code.
 *
 *   java EnactorRace.java
 *
 * Two "enactors" apply DNS plans. Enactor 1 holds an OLD plan and is slow. Enactor 2 applies a
 * NEW plan, then cleans up plans much older than the one it applied. Latches force the exact
 * interleaving AWS described, so the result is the same on every run.
 */
public class EnactorRace {

    record Plan(int generation, String ips) {}

    /** Plans that exist, by generation. The DNS record points at one of them. */
    static class DnsStore {
        final Map<Integer, Plan> plans = new ConcurrentHashMap<>();
        final AtomicReference<Plan> live = new AtomicReference<>();

        String resolve() {
            Plan p = live.get();
            return (p == null || !plans.containsKey(p.generation())) ? "<EMPTY>" : p.ips();
        }
    }

    // ---------- the bug ----------
    static void buggyApply(DnsStore dns, Plan plan, CountDownLatch slowPart) throws InterruptedException {
        Plan current = dns.live.get();
        if (current == null || plan.generation() > current.generation()) {   // checked ONCE
            slowPart.await();                                                // slow retries...
            dns.live.set(plan);                                              // ...then write blindly
        }
    }

    static void buggyCleanup(DnsStore dns, int appliedGeneration) {
        dns.plans.keySet().removeIf(g -> g < appliedGeneration - 5);         // may delete the live plan
    }

    // ---------- the fix ----------
    static boolean safeApply(DnsStore dns, Plan plan, CountDownLatch slowPart) throws InterruptedException {
        slowPart.await();                                                    // slow retries happen first
        while (true) {                                                       // check AT write time
            Plan current = dns.live.get();
            if (current != null && plan.generation() <= current.generation()) {
                return false;                                                // stale plan: skip
            }
            if (dns.live.compareAndSet(current, plan)) return true;          // compare-and-set
        }
    }

    static void safeCleanup(DnsStore dns, int appliedGeneration) {
        int liveGen = dns.live.get().generation();
        dns.plans.keySet().removeIf(g -> g < appliedGeneration - 5 && g != liveGen);  // never the live one
    }

    static void run(String label, boolean fixed) throws Exception {
        DnsStore dns = new DnsStore();
        Plan oldPlan = new Plan(100, "10.0.0.1, 10.0.0.2");
        Plan newPlan = new Plan(120, "10.0.1.1, 10.0.1.2");
        dns.plans.put(oldPlan.generation(), oldPlan);
        dns.plans.put(newPlan.generation(), newPlan);
        dns.live.set(new Plan(99, "10.0.0.9"));
        dns.plans.put(99, dns.live.get());

        CountDownLatch enactor1Checked = new CountDownLatch(1);
        CountDownLatch enactor1MayWrite = new CountDownLatch(1);
        CountDownLatch enactor1Done = new CountDownLatch(1);

        Thread enactor1 = Thread.ofPlatform().start(() -> {   // slow, holds the OLD plan
            try {
                enactor1Checked.countDown();
                if (fixed) safeApply(dns, oldPlan, enactor1MayWrite);
                else buggyApply(dns, oldPlan, enactor1MayWrite);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                enactor1Done.countDown();
            }
        });

        enactor1Checked.await();
        Thread.sleep(50);                                     // enactor 1 has passed its check
        dns.live.set(newPlan);                                // enactor 2 applies the NEW plan
        enactor1MayWrite.countDown();                         // enactor 1 finally writes
        enactor1Done.await();
        if (fixed) safeCleanup(dns, newPlan.generation());    // enactor 2 cleans up old plans
        else buggyCleanup(dns, newPlan.generation());
        enactor1.join();

        System.out.printf("%-6s live plan = gen %d, dynamodb resolves to: %s%n",
            label, dns.live.get().generation(), dns.resolve());
    }

    public static void main(String[] args) throws Exception {
        run("BUG:", false);
        run("FIX:", true);
    }
}
