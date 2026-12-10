package com.niranjankagri.checkout.chaos;

/**
 * One request of the load, as the client saw it.
 *
 * @param kind        "order" or "products"
 * @param startMillis when it was sent, in ms since the scenario started
 * @param millis      how long the answer took
 * @param status      the HTTP status, or 0 when the client got no answer at all
 * @param orderStatus the order status in the answer, or ""
 * @param error       the client-side exception, or ""
 */
public record Sample(String kind, long startMillis, long millis, int status, String orderStatus, String error) {

    /** True for an order that was confirmed in the answer. */
    public boolean confirmed() {
        return status == 201;
    }
}
