# Production Incident Room: runnable repros

Real production bugs, **broken on purpose so you can watch them fail**, then fixed.
Every folder matches an episode of *Production Incident Room* on the ToolStack YouTube channel (one-minute Shorts).

**Watch the incidents:** [YouTube](https://www.youtube.com/@toolstackguide) · [Facebook](https://www.facebook.com/toolstackguide)


> 📬 **Free PDF: 10 production incident questions senior backend interviews ask**, with answers, plus one real incident every Friday. [Get it here](https://toolstack-2.kit.com/c4a393f050?utm_source=github&utm_medium=readme&utm_campaign=production-incident-room)

[![Open in GitHub Codespaces](https://github.com/codespaces/badge.svg)](https://codespaces.new/toolstackdev/production-incident-room)

Click the button to get Java 21 and PostgreSQL 16 in your browser. There's nothing to install, and it runs on your own free GitHub Codespaces hours.
Or clone it and run locally with Java 21+ (and Docker for the SQL repro).

| # | Incident | Run it | What you'll see |
|---|---|---|---|
| 001 | [Orders after midnight vanished](001-midnight-timezone) | `java 001-midnight-timezone/MidnightOrderDemo.java` | 2 of 3 orders land in yesterday's report; with `Instant`, 0 |
| 003 | [@Transactional didn't roll back](003-transactional-self-call) | `cd 003-transactional-self-call && ./mvnw test` | With the bug, 1 ledger row survives the failure; with the fix, 0 |
| 004 | [Virtual threads froze checkout](004-virtual-thread-pinning) | `java -Djdk.virtualThreadScheduler.parallelism=4 004-virtual-thread-pinning/PinningDemo.java` | `synchronized` 47× slower than `ReentrantLock` on Java 21 |
| 005 | [One empty DNS record (AWS, Oct 2025)](005-check-then-act-race) | `java 005-check-then-act-race/EnactorRace.java` | The check-then-act race leaves the endpoint `<EMPTY>` |
| 006 | [Cache stampede](006-cache-stampede) | `java 006-cache-stampede/StampedeDemo.java` | 1,000 DB queries and 30 s waits, versus 1 query |
| 007 | [Retry storm](007-retry-storm) | `java 007-retry-storm/RetryStormDemo.java` | 10.5x calls, never recovers; with backoff + budget, recovers at once |
| 008 | [Migration wiped a column](008-migration-wiped-column) | `java 008-migration-wiped-column/RollingDeployDemo.java` | 15 of 40 new phone numbers lost; with expand/contract, 0 |
| 009 | [Missing index froze checkout](009-missing-index) | `psql -f 009-missing-index/repro.sql` | Seq Scan 97 ms → Index Scan 0.08 ms |
| 011 | [A HashMap froze at 100% CPU](011-hashmap-freeze) | `java 011-hashmap-freeze/HashMapFreezeDemo.java` | Writers spin forever in `HashMap$TreeNode`; `ConcurrentHashMap`: 20 runs, 0 stuck |
| 012 | [The exception fired, the order committed](012-transactional-checked-exception) | `cd 012-transactional-checked-exception && ./mvnw test` | Checked exception: 1 order + 1 reserved item survive; with `rollbackFor`, 0 |
| 014 | [@Cacheable showed Bob Alice's cart](014-cacheable-key-collision) | `cd 014-cacheable-key-collision && ./mvnw test` | No-arg `@Cacheable`: Bob gets Alice's cart; keyed by user, his own |
| LF01 | [Facebook turned itself off to fix itself (2010)](lf01-facebook-feedback-loop) | `java lf01-facebook-feedback-loop/FeedbackLoopDemo.java` | Self-repair loop: 10x DB capacity, never recovers; with 3 patterns, 0 failed requests |

Each folder has a README with the story, how to run it, and a **3-question quiz** to check you've got it.

## Want more?

- **Watch:** ToolStack on YouTube, *Production Incident Room* playlist
- **Read:** the long versions on dev.to: [dev.to/toolstackdev](https://dev.to/toolstackdev)
- **The Production Incident Playbook** goes deeper on every incident: what you'll see at 2 AM, a 5-minute diagnosis checklist, guardrail tests, a one-page runbook card and an interview answer. *(Coming soon.)*

Found a bug in a repro, or have a production story we should cover? Open an issue.

*ShopForge is our fictional store; the failure patterns are real. Incident Files episodes cite the company's own post-incident report; their code is our illustration.*
