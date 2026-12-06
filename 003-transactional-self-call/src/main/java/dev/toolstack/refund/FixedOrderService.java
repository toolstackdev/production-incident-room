package dev.toolstack.refund;

import org.springframework.stereotype.Service;

@Service
public class FixedOrderService {
    private final RefundProcessor refunds;

    public FixedOrderService(RefundProcessor refunds) {
        this.refunds = refunds;
    }

    public void refund(Order order) {
        refunds.process(order);         // through the proxy: transaction starts
    }
}
