package com.niranjankagri.checkout.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Base class of the tests that run the whole service: a real HTTP port, PostgreSQL, the two fakes.
 * Every test starts with no orders, full stock and no charges.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class CheckoutTest {

    @LocalServerPort
    int port;

    @Autowired
    protected JdbcClient jdbc;

    protected Api api;

    @DynamicPropertySource
    static void dependencies(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", Environment.POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", Environment.POSTGRES::getUsername);
        registry.add("spring.datasource.password", Environment.POSTGRES::getPassword);
        registry.add("checkout.inventory.url", () -> "http://localhost:" + Environment.INVENTORY.port());
        registry.add("checkout.payment.url", () -> "http://localhost:" + Environment.PAYMENT.port());
        // The reconciler runs often in tests, and only touches orders untouched for 4 s (a request takes at most ~2.4 s)
        registry.add("checkout.reconcile.interval", () -> "500ms");
        registry.add("checkout.reconcile.settle-after", () -> "4s");
    }

    @BeforeEach
    void cleanStart() {
        jdbc.sql("DELETE FROM orders").update();
        Environment.INVENTORY.reset();
        Environment.PAYMENT.reset();
        api = new Api(port);
    }
}
