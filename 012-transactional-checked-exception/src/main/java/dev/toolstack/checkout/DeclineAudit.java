package dev.toolstack.checkout;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The cost of rollbackFor = Exception.class: the declined attempt would roll back too.
 * Writing it in its own transaction keeps the record. Separate bean, so the call goes through the proxy.
 */
@Service
public class DeclineAudit {
    private final JdbcTemplate jdbc;

    public DeclineAudit(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDecline(long orderId, String reason) {
        jdbc.update("INSERT INTO declines (order_id, reason) VALUES (?, ?)", orderId, reason);
    }

    public long count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM declines", Long.class);
    }
}
