package dev.toolstack.refund;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The incident: refund() calls processRefund() on `this`, so the transaction proxy is skipped. */
@Service
public class BuggyOrderService {
    private final LedgerRepository ledger;
    private final OrderRepository orders;

    public BuggyOrderService(LedgerRepository ledger, OrderRepository orders) {
        this.ledger = ledger;
        this.orders = orders;
    }

    public void refund(Order order) {
        processRefund(order);           // self-invocation: no proxy, no transaction
    }

    @Transactional
    public void processRefund(Order order) {
        ledger.debit(order);            // commits on its own
        orders.markRefunded(order);     // throws: nothing to roll back
    }
}
