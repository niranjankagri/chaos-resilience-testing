package com.niranjankagri.checkout.catalog;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The catalog. It needs only the database, so it should stay fast while the payment provider is slow:
 * one of the things the bulkhead scenario checks.
 */
@RestController
public class ProductController {

    private final ProductRepository products;

    public ProductController(ProductRepository products) {
        this.products = products;
    }

    @GetMapping("/products")
    public List<Product> list() {
        return products.findAll();
    }
}
