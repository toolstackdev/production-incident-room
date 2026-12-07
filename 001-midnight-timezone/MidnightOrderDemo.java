import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * Incident 001 repro: orders after midnight vanish from "today's" sales report. Java 21+, no dependencies.
 *
 *   java MidnightOrderDemo.java
 *
 * The server runs in UTC. The business (and its customers) are in India, IST = UTC+05:30.
 * Three orders are placed on 6 Dec 2026 IST: 00:30, 03:15 and 11:00. The report asks for 6 Dec.
 * The clocks are fixed so the output is the same on every machine.
 */
public class MidnightOrderDemo {
    static final ZoneId BUSINESS = ZoneId.of("Asia/Kolkata");
    static final LocalDate REPORT_DAY = LocalDate.of(2026, 12, 6);

    public static void main(String[] args) {
        List<ZonedDateTime> placedInIndia = List.of(
                ZonedDateTime.of(2026, 12, 6, 0, 30, 0, 0, BUSINESS),
                ZonedDateTime.of(2026, 12, 6, 3, 15, 0, 0, BUSINESS),
                ZonedDateTime.of(2026, 12, 6, 11, 0, 0, 0, BUSINESS));

        System.out.println("Report for " + REPORT_DAY + " (business zone " + BUSINESS + ", server zone UTC)\n");
        System.out.println("order placed (IST)  | bug: LocalDateTime.now() on a UTC server | fix: Instant + business zone");

        int bugCount = 0, fixCount = 0;
        for (ZonedDateTime placed : placedInIndia) {
            Clock serverClock = Clock.fixed(placed.toInstant(), ZoneOffset.UTC);   // the JVM default zone is UTC

            // the bug: a zone-less timestamp taken in the server's zone
            LocalDateTime createdAt = LocalDateTime.now(serverClock);
            LocalDate bugDay = createdAt.toLocalDate();

            // the fix: store the moment, convert to the business zone only when asking "which day?"
            Instant created = Instant.now(serverClock);
            LocalDate fixDay = created.atZone(BUSINESS).toLocalDate();

            if (bugDay.equals(REPORT_DAY)) bugCount++;
            if (fixDay.equals(REPORT_DAY)) fixCount++;
            System.out.printf("%-19s | stored %s -> day %s %-6s | day %s %s%n",
                    placed.toLocalDateTime(), createdAt, bugDay, bugDay.equals(REPORT_DAY) ? "" : "MISSED",
                    fixDay, fixDay.equals(REPORT_DAY) ? "" : "MISSED");
        }
        System.out.printf("%nOrders in the %s report: bug %d of 3, fix %d of 3%n", REPORT_DAY, bugCount, fixCount);
    }
}
