package dev.toolstack.checkout;

/** Checked: extends Exception, not RuntimeException. That is the whole bug. */
public class PaymentDeclinedException extends Exception {
    public PaymentDeclinedException(String message) {
        super(message);
    }
}
