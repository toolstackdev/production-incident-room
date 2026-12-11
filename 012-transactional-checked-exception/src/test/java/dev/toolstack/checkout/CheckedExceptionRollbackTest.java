package dev.toolstack.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class CheckedExceptionRollbackTest {

    @Autowired BuggyCheckoutService buggy;
    @Autowired FixedCheckoutService fixed;
    @Autowired Store store;
    @Autowired DeclineAudit audit;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM orders");
        jdbc.update("DELETE FROM declines");
        jdbc.update("MERGE INTO stock (sku, reserved) KEY (sku) VALUES ('KETTLE', 0)");
    }

    @Test
    void checkedExceptionCommitsTheOrderAndTheStock() {
        assertThrows(PaymentDeclinedException.class, () -> buggy.place(9071, "KETTLE"));

        System.out.printf("BUGGY  orders left: %d, stock reserved: %d%n", store.orders(), store.reserved("KETTLE"));
        assertThat(store.orders()).as("the bug: the declined order committed").isEqualTo(1);
        assertThat(store.reserved("KETTLE")).as("and so did the stock reservation").isEqualTo(1);
    }

    @Test
    void rollbackForRollsBackEverythingButKeepsTheAuditRow() {
        assertThrows(PaymentDeclinedException.class, () -> fixed.place(9071, "KETTLE"));

        System.out.printf("FIXED  orders left: %d, stock reserved: %d, decline audit rows: %d%n",
                store.orders(), store.reserved("KETTLE"), audit.count());
        assertThat(store.orders()).as("the fix: the order rolled back").isZero();
        assertThat(store.reserved("KETTLE")).as("and the stock was released").isZero();
        assertThat(audit.count()).as("REQUIRES_NEW kept the record of the decline").isEqualTo(1);
    }
}
