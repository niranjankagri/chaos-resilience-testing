package com.niranjankagri.checkout.resilience;

import com.niranjankagri.checkout.inventory.InventoryClient;
import com.niranjankagri.checkout.inventory.Reservation;
import java.util.UUID;

/** The inventory client with its policy around every call. */
public class ResilientInventoryClient implements InventoryClient {

    private final InventoryClient delegate;
    private final DependencyPolicy policy;

    public ResilientInventoryClient(InventoryClient delegate, DependencyPolicy policy) {
        this.delegate = delegate;
        this.policy = policy;
    }

    @Override
    public Reservation reserve(UUID orderId, String sku, int quantity) {
        return policy.call(() -> delegate.reserve(orderId, sku, quantity));
    }

    @Override
    public void release(UUID orderId) {
        policy.call(() -> {
            delegate.release(orderId);
            return null;
        });
    }
}
