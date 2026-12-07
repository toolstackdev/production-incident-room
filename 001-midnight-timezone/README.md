# 001: Orders after midnight vanished from the sales report

The server runs in UTC; the business is in India (UTC+05:30). Orders are stamped with `LocalDateTime.now()`, which has no zone, so a 00:30 IST order is stored as 19:00 the previous day.

```bash
java MidnightOrderDemo.java
```

| Order placed (IST) | Bug: day in report | Fix: day in report |
|---|---|---|
| 6 Dec 00:30 | 5 Dec (missed) | 6 Dec |
| 6 Dec 03:15 | 5 Dec (missed) | 6 Dec |
| 6 Dec 11:00 | 6 Dec | 6 Dec |

Bug: 1 of 3 orders in the 6 Dec report. Fix: 3 of 3. See [repro-output.txt](repro-output.txt).

**Fix:** store the moment (`Instant`, or `timestamptz` in Postgres) and convert to the business zone only when you ask which day it was.

## Quiz

1. Why does `LocalDateTime.now()` give a different answer on a UTC server and on your laptop?
2. Which Postgres column type matches `Instant`?
3. Between 00:00 and 05:30 IST, how many hours of orders land on the wrong day?

<details><summary>Answers</summary>

1. It uses the JVM default zone and then throws the zone away.
2. `timestamptz` (it stores a UTC instant).
3. 5.5 hours, every day.
</details>
