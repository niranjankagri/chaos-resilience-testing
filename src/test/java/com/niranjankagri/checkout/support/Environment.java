package com.niranjankagri.checkout.support;

import com.niranjankagri.checkout.fakes.FakeInventory;
import com.niranjankagri.checkout.fakes.FakePayment;
import eu.rekawek.toxiproxy.Proxy;
import eu.rekawek.toxiproxy.ToxiproxyClient;
import eu.rekawek.toxiproxy.model.Toxic;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.testcontainers.containers.Network;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.toxiproxy.ToxiproxyContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The service's three dependencies, started once for the whole test run, each behind its own Toxiproxy
 * proxy:
 *
 * <pre>
 * checkout service ─► Toxiproxy :8666 ─► PostgreSQL (container on the same Docker network)
 *                  ─► Toxiproxy :8667 ─► fake inventory (in this JVM, reached through host.docker.internal)
 *                  ─► Toxiproxy :8668 ─► fake payment provider (in this JVM)
 * </pre>
 *
 * With no toxic on a proxy, it simply passes the bytes on; every test runs this way, the chaos tests add
 * faults on top.
 */
public final class Environment {

    private static final Network NETWORK = Network.newNetwork();

    public static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
                    .withNetwork(NETWORK)
                    .withNetworkAliases("postgres");
    public static final ToxiproxyContainer TOXIPROXY =
            new ToxiproxyContainer(DockerImageName.parse("ghcr.io/shopify/toxiproxy:2.12.0"))
                    .withNetwork(NETWORK)
                    // Straight to the host, no tunnel: built into Docker Desktop, "host-gateway" on Linux
                    .withExtraHost("host.docker.internal", "host-gateway");
    public static final FakeInventory INVENTORY = new FakeInventory();
    public static final FakePayment PAYMENT = new FakePayment();

    public static final Proxy DATABASE_PROXY;
    public static final Proxy INVENTORY_PROXY;
    public static final Proxy PAYMENT_PROXY;

    private static final int DATABASE_PORT = 8666;
    private static final int INVENTORY_PORT = 8667;
    private static final int PAYMENT_PORT = 8668;

    static {
        POSTGRES.start();
        TOXIPROXY.start();
        ToxiproxyClient control = new ToxiproxyClient(TOXIPROXY.getHost(), TOXIPROXY.getControlPort());
        try {
            DATABASE_PROXY = control.createProxy("postgres", "0.0.0.0:" + DATABASE_PORT, "postgres:5432");
            INVENTORY_PROXY = control.createProxy("inventory", "0.0.0.0:" + INVENTORY_PORT,
                    "host.docker.internal:" + INVENTORY.port());
            PAYMENT_PROXY = control.createProxy("payment", "0.0.0.0:" + PAYMENT_PORT,
                    "host.docker.internal:" + PAYMENT.port());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Environment() {
    }

    /**
     * The JDBC URL through the proxy, with pgjdbc's own timeouts: connect 1 s, login 1 s, socket 2 s. They end
     * a query or a new connection on a dead network instead of waiting for the operating system's TCP timeout.
     */
    public static String jdbcUrl() {
        return "jdbc:postgresql://" + TOXIPROXY.getHost() + ":" + TOXIPROXY.getMappedPort(DATABASE_PORT) + "/"
                + POSTGRES.getDatabaseName() + "?connectTimeout=1&loginTimeout=1&socketTimeout=2";
    }

    public static String inventoryUrl() {
        return "http://" + TOXIPROXY.getHost() + ":" + TOXIPROXY.getMappedPort(INVENTORY_PORT);
    }

    public static String paymentUrl() {
        return "http://" + TOXIPROXY.getHost() + ":" + TOXIPROXY.getMappedPort(PAYMENT_PORT);
    }

    /** Removes every fault: all toxics off, all proxies on. */
    public static void healAll() {
        for (Proxy proxy : new Proxy[] {DATABASE_PROXY, INVENTORY_PROXY, PAYMENT_PROXY}) {
            try {
                for (Toxic toxic : proxy.toxics().getAll()) {
                    toxic.remove();
                }
                proxy.enable();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        INVENTORY.failEvery(0);
    }
}
