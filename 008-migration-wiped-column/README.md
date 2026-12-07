# 008: A migration wiped customers' new phone numbers

A rename migration (`ADD phone_number`, copy, `DROP phone`) ships in the same release as the code change. During the rolling deploy, old servers still write `phone` after the copy, then the drop deletes those writes and old servers start failing.

```bash
java RollingDeployDemo.java
```

| Migration | New numbers lost | Failed requests |
|---|---|---|
| Rename in one release (the bug) | 15 of 40 | 2 |
| Expand / contract over 3 releases (the fix) | 0 of 40 | 0 |

The table is a small in-memory model with real named columns, so a dropped column really loses its data and a write to it fails as `column "phone" does not exist`. See [repro-output.txt](repro-output.txt).

**Fix (expand / contract):** release 1 adds the new column and writes both; release 2 backfills and reads the new one; release 3 drops the old column, once no running server uses it.

## Quiz

1. Why is the copy (`UPDATE ... SET phone_number = phone`) not enough?
2. During a rolling deploy, which two versions of the app run at the same time?
3. When is it safe to drop the old column?

<details><summary>Answers</summary>

1. It's a snapshot. Writes from old servers after the copy go to `phone` only.
2. The previous release and the new one, side by side, until the deploy finishes.
3. After a release in which no code reads or writes it, and the backfill is done.
</details>
