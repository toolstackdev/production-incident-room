package dev.toolstack.checkout;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class Store {
    private final JdbcTemplate jdbc;

    public Store(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void saveOrder(long orderId) {
        jdbc.update("INSERT INTO orders (id, status) VALUES (?, 'PENDING_PAYMENT')", orderId);
    }

    public void reserveStock(String sku) {
        jdbc.update("UPDATE stock SET reserved = reserved + 1 WHERE sku = ?", sku);
    }

    /** A declined card. Every card declines in this repro. */
    public void charge(long orderId) throws PaymentDeclinedException {
        throw new PaymentDeclinedException("card declined (order " + orderId + ")");
    }

    public long orders() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM orders", Long.class);
    }

    public long reserved(String sku) {
        return jdbc.queryForObject("SELECT reserved FROM stock WHERE sku = ?", Long.class, sku);
    }
}
