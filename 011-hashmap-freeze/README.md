# Incident 011 repro: a HashMap froze the app at 100% CPU

A single Java file, nothing to install except Java 21.

ShopForge kept a product cache in a plain `HashMap`, shared by every request thread. Under load the
CPU hit 100%, every request hung, and the logs showed no errors. A restart "fixed" it until the next spike.
A thread dump showed request threads stuck `RUNNABLE` inside `HashMap$TreeNode` methods.

Two threads changed the same bin at the same time (one resizing, one inserting). The bin's links ended up
pointing at each other, and any thread that walked that bin looped forever.

Run it:

    java 011-hashmap-freeze/HashMapFreezeDemo.java          # plain HashMap
    java 011-hashmap-freeze/HashMapFreezeDemo.java fixed    # ConcurrentHashMap

What you'll see (our run, Java 21, in `repro-output.txt`):

    trial  1: STUCK: 3 writer(s) still RUNNABLE after 15 s
              writer-0 at java.base/java.util.HashMap$TreeNode.putTreeVal(HashMap.java:2176)
    HashMap: 1 stuck, 0 crashed, 0 lost writes

    ConcurrentHashMap: 0 stuck, 0 crashed, 0 lost writes

The stuck frame varies between runs (`root`, `split`, `putTreeVal`). We use a deliberately weak `hashCode`
(64 buckets) so the race shows up on every run. With normal keys it's rarer, which is why in production it
only shows up under peak load.

## The fix, and what it costs

```java
Map<Long, Product> cache = new ConcurrentHashMap<>();
Product get(long id) { return cache.computeIfAbsent(id, repo::load); }
```

`computeIfAbsent` runs the loader **while holding the lock on that bin**, so other threads writing to keys
in the same bin wait for it. The `ConcurrentHashMap` Javadoc says the mapping function should be short and simple.
A slow database call inside it moves the bottleneck instead of removing it. Keep the loader fast, or load outside and use `putIfAbsent`.

## Quiz

1. Why does a race on a `HashMap` show up as 100% CPU instead of an exception?
2. What's the first thing to capture when CPU is pinned and nothing is logged?
3. What does `computeIfAbsent` on a `ConcurrentHashMap` block while the loader runs?

<details><summary>Answers</summary>

1. The race corrupts the bin's links into a cycle. Walking a cycle is an infinite loop, and nothing throws.
2. A thread dump (`jstack <pid>` or `jcmd <pid> Thread.print`), taken twice a few seconds apart. Threads that stay `RUNNABLE` in the same frame are your loop.
3. Other updates to keys that hash to the same bin. So keep the mapping function short.
</details>
