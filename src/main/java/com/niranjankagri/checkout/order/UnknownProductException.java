package com.niranjankagri.checkout.order;

/** The order names a SKU the catalog does not have. */
public class UnknownProductException extends RuntimeException {

    public UnknownProductException(String sku) {
        super("unknown product " + sku);
    }
}
