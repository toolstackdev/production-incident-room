# LF01: Facebook turned itself off to fix itself (Sept 2010)

On Sept 23, 2010, Facebook was down or unreachable for many users for about 2.5 hours. Its engineers called it their worst outage in over four years. The cause was a system built to *repair* the site.

What Facebook's own note says happened:
- An automated system checked cached config values. When it found an invalid one, it replaced it with the value from the persistent store.
- A config change put a value into the persistent store that the system read as invalid. Every client tried to fix it with a database query, and the database cluster got hundreds of thousands of queries a second.
- A client that got a database **error** treated it as an invalid value and **deleted the cache entry**. So failures caused more queries, and the databases couldn't recover, even after the original problem was fixed.
- To stop it, Facebook stopped all traffic to that database cluster, which meant turning off the site. Then they slowly let people back on.

Source: Facebook Engineering, *More Details on Today's Outage*, Robert Johnson, 2010-09-23.

```bash
java FeedbackLoopDemo.java
```

A deterministic simulation of that mechanism, in 100 ms ticks. **The scale is ours, not Facebook's:** 200,000 reads/s of one hot config key, a database that can answer 20,000 queries/s, and 500 web servers. The bad value is written at t=5s and reverted at t=15s.

| Version | Peak DB load | After the bad value is reverted (t=15s) | Failed user requests |
|---|---|---|---|
| Naive self-repair (the bug) | 200,000 q/s (10x capacity) | **Never recovers.** It's still down at t=40s, when the site is turned off. Ramping traffic back brings it up. | 6,950,000 |
| Single-flight + repair budget + circuit breaker + serve last-known-good | 500 q/s | Healthy the whole time. The first good repair restores the cache. | 0 |

See [repro-output.txt](repro-output.txt) for the full timeline.

## The three patterns

1. **Single-flight / budget:** at most one repair per key per server, and at most 1 per second. Hundreds of thousands of identical repairs become a few hundred.
2. **Errors aren't data:** a database error tells you nothing about the value. Keep serving the last known good value; never delete the cache entry on an error.
3. **Brakes on automation:** use a circuit breaker with jittered backoff on the repair path, plus a kill switch you can flip without turning off the site.

Also: validate config when it's **written**, so a bad value never reaches the source of truth.

## Quiz

1. The bad value was reverted at t=15s. Why did the naive version stay down?
2. Why is deleting the cache entry on a DB error the step that closes the loop?
3. Why does the fixed version keep serving the *old* value while the store holds a bad one?

<details><summary>Answers</summary>

1. The loop no longer needed the bad value. DB errors deleted the cache, every request missed, and the overloaded DB failed again. It runs on its own errors.
2. Every delete turns the next request into a miss, and every miss is another query to the database that is already failing.
3. A slightly stale config is far less harmful than an outage. The new value is only used once a repair confirms it's valid.
</details>
