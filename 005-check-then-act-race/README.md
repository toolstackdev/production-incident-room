# 005: One empty DNS record (AWS us-east-1, October 2025)

A simplified **check-then-act** race, modelled on AWS's own post-event summary (https://aws.amazon.com/message/101925/). This is our illustration, not AWS's code.
A slow worker checked that its DNS plan was newer, then wrote it much later, over a newer plan. Cleanup then deleted that "old" plan, which was by then the live one.

```bash
java EnactorRace.java
```

```text
BUG:   live plan = gen 100, dynamodb resolves to: <EMPTY>
FIX:   live plan = gen 120, dynamodb resolves to: 10.0.1.1, 10.0.1.2
```

Latches force the exact interleaving, so the result is the same on every run.

## Quiz

1. Why was the freshness check useless by the time the slow worker wrote?
2. How do you make "check, then write" one atomic step in SQL?
3. What must a cleanup job check before deleting old data?

<details><summary>Answers</summary>

1. It ran once, before the slow retries. The state changed in between, so the check was stale.
2. A conditional update: `UPDATE ... SET gen = :new WHERE gen < :new`. If 0 rows were updated, your write was stale.
3. That the data isn't live or still referenced, not just that it's old.
</details>
