package com.niranjankagri.checkout.inventory;

/** What the inventory service answered to a reservation. */
public enum Reservation {
    /** The stock is held for the order. */
    RESERVED,
    /** Not enough stock: a business answer, not a failure. */
    OUT_OF_STOCK
}
