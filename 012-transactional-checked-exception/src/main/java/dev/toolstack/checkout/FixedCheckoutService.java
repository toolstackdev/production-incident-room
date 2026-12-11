package dev.toolstack.checkout;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FixedCheckoutService {
    private final Store store;
    private final DeclineAudit audit;

    public FixedCheckoutService(Store store, DeclineAudit audit) {
        this.store = store;
        this.audit = audit;
    }

    @Transactional(rollbackFor = Exception.class)
    public void place(long orderId, String sku) throws PaymentDeclinedException {
        store.saveOrder(orderId);
        store.reserveStock(sku);
        try {
            store.charge(orderId);
        } catch (PaymentDeclinedException e) {
            audit.recordDecline(orderId, e.getMessage());   // survives the rollback: REQUIRES_NEW
            throw e;
        }
    }
}
