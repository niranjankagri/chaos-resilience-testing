package com.niranjankagri.checkout.support;

import com.niranjankagri.checkout.fakes.FakeInventory;
import com.niranjankagri.checkout.fakes.FakePayment;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The service's three dependencies, started once for the whole test run: PostgreSQL in a container and the
 * two fake HTTP dependencies in this JVM.
 */
public final class Environment {

    public static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
    public static final FakeInventory INVENTORY = new FakeInventory();
    public static final FakePayment PAYMENT = new FakePayment();

    static {
        POSTGRES.start();
    }

    private Environment() {
    }
}
