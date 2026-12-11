# Incident 012 repro: the exception fired, the order still committed

A minimal Spring Boot app (in-memory H2 database, nothing to install except Java 21).

ShopForge's checkout is `@Transactional`. It saves the order, reserves stock, then charges the card.
The card is declined and the payment client throws `PaymentDeclinedException`, a **checked** exception.
Spring's default rule is to roll back only on unchecked exceptions (`RuntimeException`, `Error`), so it
**commits**. Every declined card left a pending order and a reserved item on the shelf.

- `BuggyCheckoutService`: plain `@Transactional`, so the declined order commits.
- `FixedCheckoutService`: `@Transactional(rollbackFor = Exception.class)`, so it rolls back.
- `DeclineAudit`: the cost of the fix. With `rollbackFor`, the record of the declined attempt would roll back too.
  Writing it in its own `REQUIRES_NEW` transaction keeps it.

Run the tests:

    ./mvnw test        (macOS / Linux)
    mvnw.cmd test      (Windows)

What you'll see:

    BUGGY  orders left: 1, stock reserved: 1
    FIXED  orders left: 0, stock reserved: 0, decline audit rows: 1

Try it: uncomment the DEBUG line in `application.properties`. The bug logs `Committing JDBC transaction`
right after the exception. The fix logs `Rolling back`.

## The fix, and what it costs

`rollbackFor = Exception.class` rolls back on **every** checked exception, including the ones you were using
as a normal business outcome. Anything you wanted to keep, like the audit row of the declined card, goes with it.
Keep it in a separate bean with `Propagation.REQUIRES_NEW`. Calling it on `this` skips the proxy (see incident 003).

## Quiz

1. By default, which exceptions make `@Transactional` roll back?
2. Name two ways to make a checked exception roll back.
3. Why must `DeclineAudit` be a separate bean?

<details><summary>Answers</summary>

1. Unchecked ones: `RuntimeException` and its subclasses, and `Error`. Checked exceptions commit.
2. `@Transactional(rollbackFor = PaymentDeclinedException.class)` (or `Exception.class`), or make the exception extend `RuntimeException`.
3. `REQUIRES_NEW` is applied by the Spring proxy. A call on `this` never goes through it, so no new transaction starts.
</details>
