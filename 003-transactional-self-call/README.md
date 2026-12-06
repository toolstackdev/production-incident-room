# Incident 003 repro: @Transactional didn't roll back

A minimal Spring Boot app (in-memory H2 database, nothing to install except Java 21).

- `BuggyOrderService`: `refund()` calls `@Transactional processRefund()` on `this`, so no transaction starts.
- `FixedOrderService` + `RefundProcessor`: the same work in its own bean, called through the proxy.
- `RefundRollbackTest`: forces the second write to fail. With the bug, the debit stays (1 ledger row). With the fix, it rolls back (0 rows).

Run the tests:

    ./mvnw test        (macOS / Linux)
    mvnw.cmd test      (Windows)

Try it: uncomment the TRACE line in `application.properties` and run again. You'll see
`Getting transaction for [...RefundProcessor.process]` for the fix, and nothing for the buggy self-call.

## Quiz

1. Why does `this.processRefund()` skip the transaction?
2. By default, which exceptions trigger a rollback?
3. How do you prove a rollback works?

<details><summary>Answers</summary>

1. Spring applies `@Transactional` through a proxy, and a call on `this` never goes through the proxy.
2. Unchecked exceptions (`RuntimeException`, `Error`). Checked exceptions commit unless you set `rollbackFor`.
3. A test that forces the second write to fail and asserts the first write is gone, like `RefundRollbackTest`.
</details>
