package dev.toolstack.refund;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LedgerRepository {
    private final JdbcTemplate jdbc;

    public LedgerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Write 1: money leaves. */
    public void debit(Order order) {
        jdbc.update("INSERT INTO ledger (order_id, amount) VALUES (?, ?)", order.id(), order.amount().negate());
    }

    public long count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ledger", Long.class);
    }
}
