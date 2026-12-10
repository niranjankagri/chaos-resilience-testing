package com.niranjankagri.checkout.payment;

import java.util.UUID;

/** The payment provider. Every call carries the order id as idempotency key. */
public interface PaymentClient {

    /**
     * Charges the order. Sent again with the same key, the provider returns the first charge instead of
     * taking the money twice.
     *
     * @throws com.niranjankagri.checkout.dependency.DependencyUnavailableException when there is no answer
     */
    Charge charge(UUID orderId, long amountCents);

    /** What the provider knows about the order's charge. */
    Charge status(UUID orderId);

    /**
     * Cancels the order's charge if it has not been captured: the provider then refuses any later request
     * with this key, so a charge request still travelling through a slow network cannot land afterwards.
     * Returns CANCELLED, or CAPTURED when it was too late.
     */
    Charge cancel(UUID orderId);
}
