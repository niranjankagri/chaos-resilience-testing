package com.niranjankagri.checkout.order;

/** Where an order is. */
public enum OrderStatus {
    /** Stored, stock and payment not settled yet. Normally lasts one request. */
    PENDING(false),
    /** Stock reserved and the customer charged. */
    CONFIRMED(true),
    /** The charge request got no answer: the customer may or may not have been charged. The reconciler finds out. */
    PAYMENT_PENDING(false),
    /** A business answer: out of stock, or the payment was declined. */
    REJECTED(true),
    /** A dependency was not available; nothing was charged. The customer can try again. */
    FAILED(true);

    private final boolean terminal;

    OrderStatus(boolean terminal) {
        this.terminal = terminal;
    }

    /** True when the order will not change any more. */
    public boolean terminal() {
        return terminal;
    }
}
