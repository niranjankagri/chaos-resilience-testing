package com.niranjankagri.checkout.payment;

/**
 * The payment provider's answer about one charge.
 *
 * @param status    what happened
 * @param paymentId the provider's id of the charge, when there is one
 */
public record Charge(Status status, String paymentId) {

    /** The states a charge can be in at the provider. */
    public enum Status {
        /** The money was taken. */
        CAPTURED,
        /** The provider refused the charge (a business answer). */
        DECLINED,
        /** The charge was cancelled before it happened; a late request with the same key is refused. */
        CANCELLED,
        /** The provider has never seen this key. */
        NOT_FOUND
    }
}
