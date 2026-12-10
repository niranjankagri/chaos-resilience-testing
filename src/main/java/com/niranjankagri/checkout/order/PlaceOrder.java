package com.niranjankagri.checkout.order;

/**
 * The body of {@code POST /orders}. Checked when built, so a bad request never reaches the flow.
 *
 * @param customerId who orders
 * @param sku        what
 * @param quantity   how many, 1 to 10
 */
public record PlaceOrder(String customerId, String sku, int quantity) {

    public PlaceOrder {
        if (customerId == null || customerId.isBlank() || sku == null || sku.isBlank()) {
            throw new IllegalArgumentException("customerId and sku are required");
        }
        if (quantity < 1 || quantity > 10) {
            throw new IllegalArgumentException("quantity must be 1 to 10");
        }
    }
}
