# 009: One missing index froze checkout

`SELECT * FROM orders WHERE customer_id = ?` on 2 million rows, with no index on `customer_id`.

In Codespaces, Postgres is already running:

```bash
psql -f repro.sql
```

Locally with Docker (the commands are also at the top of `repro.sql`):

```bash
docker run --rm -d --name pg-repro -e POSTGRES_PASSWORD=repro postgres:16
docker cp repro.sql pg-repro:/repro.sql
docker exec pg-repro psql -U postgres -f /repro.sql
```

What we measured: `Parallel Seq Scan` 97.4 ms → `Bitmap Index Scan` 0.08 ms (see `repro-output.txt`).

## Quiz

1. Does PostgreSQL automatically index foreign key columns?
2. Why use `CREATE INDEX CONCURRENTLY` in production?
3. How do slow queries take down unrelated endpoints?

<details><summary>Answers</summary>

1. No. Only primary keys and unique constraints get an index automatically.
2. A plain `CREATE INDEX` blocks writes to the table until it finishes. `CONCURRENTLY` doesn't, but it can't run inside a transaction.
3. They hold pool connections longer, so the pool runs dry and every request waits.
</details>
