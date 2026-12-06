package dev.toolstack.refund;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest
class RefundRollbackTest {

    @Autowired BuggyOrderService buggy;
    @Autowired FixedOrderService fixed;
    @Autowired LedgerRepository ledger;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean OrderRepository orders;   // Spring Boot 3.4+; use @SpyBean on older versions

    final Order order = new Order(42, new BigDecimal("99.00"));

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM ledger");
        jdbc.update("DELETE FROM orders");
        jdbc.update("INSERT INTO orders (id, status) VALUES (42, 'PAID')");
        // the second write fails, like the 2 AM incident
        doThrow(new RuntimeException("boom")).when(orders).markRefunded(any());
    }

    @Test
    void selfCallLeavesThePartialWriteBehind() {
        assertThrows(RuntimeException.class, () -> buggy.refund(order));

        assertThat(ledger.count())
            .as("the bug: money left, but the order was never marked refunded")
            .isEqualTo(1);
    }

    @Test
    void separateBeanRollsBackTheWholeRefund() {
        assertThrows(RuntimeException.class, () -> fixed.refund(order));

        assertThat(ledger.count())
            .as("the fix: the debit was rolled back with the failed update")
            .isZero();
    }
}
