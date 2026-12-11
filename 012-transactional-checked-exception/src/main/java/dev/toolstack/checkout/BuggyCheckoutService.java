package dev.toolstack.checkout;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BuggyCheckoutService {
    private final Store store;

    public BuggyCheckoutService(Store store) {
        this.store = store;
    }

    // Default rollback rules: RuntimeException and Error only. A checked exception COMMITS.
    @Transactional
    public void place(long orderId, String sku) throws PaymentDeclinedException {
        store.saveOrder(orderId);
        store.reserveStock(sku);
        store.charge(orderId);
    }
}
