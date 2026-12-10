package com.niranjankagri.checkout.order;

import java.time.Instant;
import java.util.UUID;

/**
 * One order. Immutable: every step of the flow returns a new copy, which is then stored.
 *
 * @param id             the order id, also the idempotency key sent to the dependencies
 * @param requestKey     the client's Idempotency-Key
 * @param customerId     who ordered
 * @param sku            what
 * @param quantity       how many
 * @param amountCents    price times quantity
 * @param status         where the order is
 * @param paymentId      the provider's charge id once captured
 * @param reason         why it was rejected or failed
 * @param releasePending true while a stock reservation may still have to be given back
 * @param createdAt      when it was placed
 */
public record Order(UUID id, String requestKey, String customerId, String sku, int quantity, long amountCents,
                    OrderStatus status, String paymentId, String reason, boolean releasePending, Instant createdAt) {

    /** A new order, before any dependency was called. */
    public static Order pending(String requestKey, String customerId, String sku, int quantity, long amountCents) {
        return new Order(UUID.randomUUID(), requestKey, customerId, sku, quantity, amountCents,
                OrderStatus.PENDING, null, null, false, Instant.now());
    }

    /** Stock held and money taken. */
    public Order confirmed(String newPaymentId) {
        return with(OrderStatus.CONFIRMED, newPaymentId, null, false);
    }

    /** The charge got no answer. */
    public Order paymentPending() {
        return with(OrderStatus.PAYMENT_PENDING, null, "payment outcome unknown", false);
    }

    /** A business refusal. Any reservation made for it has to go back. */
    public Order rejected(String why) {
        return with(OrderStatus.REJECTED, null, why, true);
    }

    /** A dependency was not available. Any reservation made for it has to go back. */
    public Order failed(String why) {
        return with(OrderStatus.FAILED, null, why, true);
    }

    private Order with(OrderStatus newStatus, String newPaymentId, String newReason, boolean newReleasePending) {
        return new Order(id, requestKey, customerId, sku, quantity, amountCents, newStatus, newPaymentId, newReason,
                newReleasePending, createdAt);
    }
}
