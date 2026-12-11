# Incident 014 repro: @Cacheable showed Bob Alice's cart

A minimal Spring Boot app (nothing to install except Java 21; no database, the default in-memory cache).

ShopForge cached the cart with `@Cacheable("carts")` on `myCart()`, a method with **no parameters**. It read the
logged-in user from the security context. Spring's default key generator builds the key from the method's
parameters. No parameters means the same key (`SimpleKey.EMPTY`) for everyone. The first user's cart got cached,
and every user after that was served it until the entry expired.

- `BuggyCartService.myCart()`: no parameters, user taken from hidden context, so every user shares one entry.
- `FixedCartService.cartFor(user)`: the user is a parameter and the key (`key = "#user"`), so each user gets their own entry.
- `CurrentUser`: a `ThreadLocal` standing in for `SecurityContextHolder`.

Run the tests:

    ./mvnw test        (macOS / Linux)
    mvnw.cmd test      (Windows)

What you'll see:

    BUGGY  bob sees alice's cart: [kettle, socks]
    FIXED  bob sees bob's cart: [headphones]

## The fix, and what it costs

One cache entry becomes one entry **per user**. A million active users means a million carts in memory.
The default `ConcurrentMapCache` never evicts, so in production use a bounded cache (for example Caffeine with
`maximumSize` and `expireAfterWrite`). A short TTL also limits how long a stale cart is shown after it changes.

## Quiz

1. What key does `@Cacheable` use for a method with no parameters?
2. Why is reading the current user inside a cached method dangerous?
3. What do you trade when you key a cache per user?

<details><summary>Answers</summary>

1. `SimpleKey.EMPTY`, the same key for every caller.
2. The key only sees parameters. Anything read from hidden context (security context, thread locals, request scope) is invisible to it.
3. Memory: one entry per user instead of one in total. Bound the cache size and set a TTL.
</details>
