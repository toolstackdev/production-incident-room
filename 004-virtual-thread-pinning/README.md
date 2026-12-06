# 004: Virtual threads froze checkout

On Java 21–23, a virtual thread that **blocks inside `synchronized`** pins its carrier thread. There are only as many carriers as CPU cores, so a few slow calls stall everything.

```bash
java -Djdk.virtualThreadScheduler.parallelism=4 PinningDemo.java
java -Djdk.virtualThreadScheduler.parallelism=4 -Djdk.tracePinnedThreads=short PinningDemo.java   # Java 21-23 only
```

What we measured (200 requests × 200 ms, 4 carriers), from `repro-output.txt`:

| Java | synchronized | ReentrantLock |
|---|---|---|
| 21 | 10,352 ms | 219 ms |
| 25 | 230 ms | 205 ms |

Java 24+ fixed the common case (JEP 491).

## Quiz

1. Why doesn't the slow call unmount the virtual thread in the `synchronized` version on Java 21?
2. Name two fixes that don't require upgrading Java.
3. Which JFR event shows pinning in production?

<details><summary>Answers</summary>

1. Holding a monitor (`synchronized`) pins the virtual thread to its carrier on Java 21–23, so the carrier waits too.
2. Replace `synchronized` with `ReentrantLock`, or move the blocking I/O outside the locked section.
3. `jdk.VirtualThreadPinned`.
</details>
