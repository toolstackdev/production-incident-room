package dev.toolstack.refund;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class OrderRepository {
    private final JdbcTemplate jdbc;

    public OrderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Write 2: the order is marked refunded. The tests make this one fail. */
    public void markRefunded(Order order) {
        jdbc.update("UPDATE orders SET status = 'REFUNDED' WHERE id = ?", order.id());
    }
}
