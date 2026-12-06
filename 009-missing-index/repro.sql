-- INCIDENT #009: One missing index froze checkout — reproduce it yourself.
-- Run:  docker run --rm -d --name pg-repro -e POSTGRES_PASSWORD=repro postgres:16
--       docker cp repro.sql pg-repro:/repro.sql
--       docker exec pg-repro psql -U postgres -f /repro.sql
\timing on
DROP TABLE IF EXISTS orders;
CREATE TABLE orders (
  id          bigint PRIMARY KEY,
  customer_id bigint,
  total       numeric
);

-- 2 million orders from 200,000 customers (smaller than the story's 10M so it runs in seconds)
INSERT INTO orders
SELECT g, (g % 200000) + 1, round((random() * 200)::numeric, 2)
FROM generate_series(1, 2000000) g;
ANALYZE orders;

-- 1) The bug: no index on customer_id -> Seq Scan over every row
EXPLAIN (ANALYZE, BUFFERS) SELECT * FROM orders WHERE customer_id = 42;

-- 2) The fix, without blocking writes (cannot run inside a transaction block)
CREATE INDEX CONCURRENTLY idx_orders_customer ON orders (customer_id);

-- 3) Same query -> Index Scan
EXPLAIN (ANALYZE, BUFFERS) SELECT * FROM orders WHERE customer_id = 42;
