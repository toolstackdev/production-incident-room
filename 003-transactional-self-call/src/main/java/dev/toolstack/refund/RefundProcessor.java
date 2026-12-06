package dev.toolstack.refund;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The fix: the transactional work lives in its own bean, so callers always go through the proxy. */
@Service
public class RefundProcessor {
    private final LedgerRepository ledger;
    private final OrderRepository orders;

    public RefundProcessor(LedgerRepository ledger, OrderRepository orders) {
        this.ledger = ledger;
        this.orders = orders;
    }

    @Transactional
    public void process(Order order) {
        ledger.debit(order);
        orders.markRefunded(order);
    }
}
