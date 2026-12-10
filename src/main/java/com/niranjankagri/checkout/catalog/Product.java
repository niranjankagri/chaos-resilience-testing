package com.niranjankagri.checkout.catalog;

/**
 * A product the shop sells.
 *
 * @param sku        stock keeping unit, the product's id
 * @param name       display name
 * @param priceCents price in cents, so money is never a floating-point number
 */
public record Product(String sku, String name, long priceCents) {
}
