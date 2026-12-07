import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Incident 008 repro: a rename migration loses writes during a rolling deploy. Java 21+, no dependencies.
 *
 *   java RollingDeployDemo.java
 *
 * The table is a tiny in-memory model of `customer` with named columns, so dropping a column really
 * deletes its data and later writes to it fail like they would in Postgres ("column does not exist").
 *
 * A rolling deploy replaces 4 servers one by one. While it runs, old servers (v1, use column `phone`)
 * and new servers (v2, use `phone_number`) serve traffic together, and customers keep updating phones.
 *
 *   One-step migration (the bug):  ADD phone_number; UPDATE ... SET phone_number = phone; DROP phone
 *   Expand/contract (the fix):     release 1 ADD + write both, release 2 backfill + read new,
 *                                  release 3 DROP phone, after no server uses it
 */
public class RollingDeployDemo {

    /** customer table: column name -> (customer id -> value). */
    static class Table {
        final Map<String, Map<Integer, String>> cols = new LinkedHashMap<>();
        Table(int rows) {
            Map<Integer, String> phone = new LinkedHashMap<>();
            for (int id = 1; id <= rows; id++) phone.put(id, "old-" + id);
            cols.put("phone", phone);
        }
        void addColumn(String c) { cols.putIfAbsent(c, new LinkedHashMap<>()); }
        void dropColumn(String c) { cols.remove(c); }
        void copy(String from, String to) { cols.get(to).putAll(cols.get(from)); }
        void write(String c, int id, String v) {
            Map<Integer, String> col = cols.get(c);
            if (col == null) throw new IllegalStateException("ERROR: column \"" + c + "\" does not exist");
            col.put(id, v);
        }
        String read(String c, int id) { return cols.containsKey(c) ? cols.get(c).get(id) : null; }
    }

    record Update(int customer, String phone) {}

    /** Customers change their phone numbers while servers are being replaced (one update per step). */
    static List<Update> traffic(int steps) {
        List<Update> u = new ArrayList<>();
        for (int i = 0; i < steps; i++) u.add(new Update(i % 50 + 1, "new-" + (i + 1)));
        return u;
    }

    static void report(String name, Table t, List<Update> updates, int errors) {
        Map<Integer, String> expected = new LinkedHashMap<>();
        for (Update u : updates) expected.put(u.customer(), u.phone());
        int lost = 0;
        for (var e : expected.entrySet()) if (!e.getValue().equals(t.read("phone_number", e.getKey()))) lost++;
        System.out.printf("%s%n  phone updates during the deploy: %d (for %d customers)%n" +
                          "  customers whose new number is gone: %d%n  failed requests on old servers: %d%n%n",
                name, updates.size(), expected.size(), lost, errors);
    }

    /** 4 servers, replaced one per 10 requests. The migration runs when the first v2 server starts. */
    static void oneStep() {
        Table t = new Table(1000);
        List<Update> updates = traffic(40);
        int errors = 0;
        boolean migrated = false;
        for (int i = 0; i < updates.size(); i++) {
            int newServers = i / 10 + 1;                  // 1..4 servers on v2
            if (!migrated) {                              // V42 runs as the first v2 server boots:
                t.addColumn("phone_number");              //   ADD COLUMN phone_number
                t.copy("phone", "phone_number");          //   UPDATE ... SET phone_number = phone (a snapshot)
                migrated = true;
            }
            Update u = updates.get(i);
            boolean onOldServer = (i % 4) >= newServers;  // round-robin across 4 servers
            try {
                t.write(onOldServer ? "phone" : "phone_number", u.customer(), u.phone());
            } catch (IllegalStateException e) { errors++; }
            if (i == 19) t.dropColumn("phone");           // DROP phone runs mid-deploy; old servers wrote there
                                                          // after the copy, so those numbers are gone
        }
        report("One-step rename (ADD + copy + DROP in one release) - the bug", t, updates, errors);
    }

    static void expandContract() {
        Table t = new Table(1000);
        List<Update> updates = traffic(40);
        int errors = 0;
        t.addColumn("phone_number");                      // release 1: EXPAND (no copy, no drop)
        for (int i = 0; i < updates.size(); i++) {
            int newServers = i / 10 + 1;
            Update u = updates.get(i);
            boolean onOldServer = (i % 4) >= newServers;
            try {
                t.write("phone", u.customer(), u.phone());               // v1 writes phone; v2 writes BOTH
                if (!onOldServer) t.write("phone_number", u.customer(), u.phone());
            } catch (IllegalStateException e) { errors++; }
        }
        t.copy("phone", "phone_number");      // release 2: backfill (every server wrote phone, so it is current), read new
        t.dropColumn("phone");                                           // release 3: CONTRACT, nobody uses phone now
        report("Expand / contract over 3 releases - the fix", t, updates, errors);
    }

    public static void main(String[] args) {
        System.out.println("customer table: 1,000 rows; rolling deploy of 4 servers; 40 phone updates while it runs\n");
        oneStep();
        expandContract();
    }
}
