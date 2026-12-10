package com.niranjankagri.checkout.catalog;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads the catalog from PostgreSQL. */
@Repository
public class ProductRepository {

    private final JdbcClient jdbc;

    public ProductRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Every product, by SKU. */
    public List<Product> findAll() {
        return jdbc.sql("SELECT sku, name, price_cents FROM products ORDER BY sku").query(Product.class).list();
    }

    /** One product, or empty for an unknown SKU. */
    public Optional<Product> find(String sku) {
        return jdbc.sql("SELECT sku, name, price_cents FROM products WHERE sku = :sku")
                .param("sku", sku)
                .query(Product.class)
                .optional();
    }
}
