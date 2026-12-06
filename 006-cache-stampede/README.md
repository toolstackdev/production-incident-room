# 006: Cache stampede

A hot cache key expires. 1,000 requests miss at the same moment and all run the same 300 ms query against a pool of 10 connections.

```bash
java StampedeDemo.java
```

| Strategy | DB queries | Slowest response |
|---|---|---|
| Naive (the bug) | 1,000 | ~30.8 s |
| Single-flight | 1 | ~0.32 s |
| Stale-while-revalidate | 1 | ~0.30 s |

## Quiz

1. Why is the naive version slow even though each query takes only 300 ms?
2. What does `@Cacheable(sync = true)` do, and what doesn't it cover?
3. Why add random jitter to TTLs?

<details><summary>Answers</summary>

1. 1,000 queries queue for 10 connections: about 100 rounds × 300 ms.
2. Concurrent misses on the same key in one JVM wait for a single load. It doesn't coordinate across instances.
3. So that keys written together don't all expire together.
</details>
