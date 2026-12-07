# 007: Retry storm kept a 10-second blip down

The payment service handles 100 calls/s; checkout sends 80/s. For 10 seconds it slows to 20 calls/s. Checkout retries a timeout 5 times instantly, and the gateway retries 3 times, so one click can become 15 calls.

```bash
java RetryStormDemo.java
```

| Policy | Payment calls for 4,800 checkouts | After the blip ends |
|---|---|---|
| Instant retries in 2 layers (the bug) | 50,169 (10.5x) | Never recovers: ~1,140 calls/s, 0.7% succeed |
| One layer, backoff + jitter, retry budget, circuit breaker | 4,816 (1.0x) | Recovers at once |

A deterministic 1-second simulation (fixed seed). An overloaded service wastes work on calls that already timed out, so the extra retries push useful throughput down further. That's why the outage outlives its cause. See [repro-output.txt](repro-output.txt).

Further reading: AWS Builders' Library, *Timeouts, retries and backoff with jitter*; Google SRE book, ch. 22 *Addressing Cascading Failures*.

## Quiz

1. Why is retrying in two layers worse than retrying in one?
2. What does jitter add on top of exponential backoff?
3. What does a retry budget limit?

<details><summary>Answers</summary>

1. Retries multiply: 5 × 3 = 15 calls per click.
2. It spreads clients out so their retries don't all land in the same second.
3. Retries as a share of normal traffic (here 10%), so a failing service never sees more than 1.1x its usual load.
</details>
