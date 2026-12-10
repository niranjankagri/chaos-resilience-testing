package com.niranjankagri.checkout;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The checkout service of a small shop: it takes an order, reserves the stock at the inventory service,
 * charges the customer at the payment provider and stores the result in PostgreSQL.
 *
 * <p>Three dependencies, any of which can be slow or gone. How the service behaves when that happens is
 * what this project tests.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class CheckoutApplication {

    public static void main(String[] args) {
        SpringApplication.run(CheckoutApplication.class, args);
    }
}
