package com.niranjankagri.checkout.inventory;

import java.util.UUID;

/** The inventory service: holds stock for an order, and gives it back. */
public interface InventoryClient {

    /**
     * Reserves {@code quantity} of {@code sku} for the order. The order id is the idempotency key: the same
     * call again returns the same reservation instead of reserving twice.
     *
     * @throws com.niranjankagri.checkout.dependency.DependencyUnavailableException when there is no answer
     */
    Reservation reserve(UUID orderId, String sku, int quantity);

    /**
     * Gives the order's stock back. Safe to call more than once, and for an order with no reservation.
     *
     * @throws com.niranjankagri.checkout.dependency.DependencyUnavailableException when there is no answer
     */
    void release(UUID orderId);
}
