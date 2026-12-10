package com.niranjankagri.checkout.flow;

import static org.assertj.core.api.Assertions.assertThat;

import com.niranjankagri.checkout.order.Reconciler;
import com.niranjankagri.checkout.support.CheckoutTest;
import com.niranjankagri.checkout.support.Environment;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The reconciler on orders that a failure left open. The orders are written straight into the database,
 * as the flow would have left them, so each case is exact.
 */
class ReconcilerTest extends CheckoutTest {

    @Autowired
    Reconciler reconciler;

    private UUID openOrder(String status, int secondsAgo) {
        return openOrder(UUID.randomUUID(), status, secondsAgo);
    }

    private UUID openOrder(UUID id, String status, int secondsAgo) {
        Timestamp then = Timestamp.from(Instant.now().minusSeconds(secondsAgo));
        jdbc.sql("INSERT INTO orders (id, request_key, customer_id, sku, quantity, amount_cents, status,"
                        + " release_pending, created_at, updated_at) VALUES (?, ?, 'c-1', 'KB-01', 1, 4999, ?, FALSE, ?, ?)")
                .params(id, "req-" + id, status, then, then)
                .update();
        Environment.INVENTORY.hold(id.toString(), "KB-01", 1);
        return id;
    }

    private String status(UUID id) {
        return jdbc.sql("SELECT status FROM orders WHERE id = ?").param(id).query(String.class).single();
    }

    @Test
    void aChargeThatWasTakenConfirmsTheOrder() throws Exception {
        // Charge first: the scheduled reconciler also runs, and must not find the order before the charge exists
        UUID id = UUID.randomUUID();
        chargeDirectly(id);
        openOrder(id, "PAYMENT_PENDING", 60);

        reconciler.reconcileOnce();

        assertThat(status(id)).isEqualTo("CONFIRMED");
        assertThat(Environment.INVENTORY.reservations()).containsKey(id.toString());
    }

    @Test
    void aChargeThatNeverArrivedIsCancelledTheOrderFailsAndTheStockGoesBack() throws Exception {
        UUID id = openOrder("PENDING", 60);

        reconciler.reconcileOnce();

        assertThat(status(id)).isEqualTo("FAILED");
        assertThat(Environment.INVENTORY.reservations()).doesNotContainKey(id.toString());
        assertThat(Environment.PAYMENT.charges().get(id.toString()).status()).isEqualTo("CANCELLED");
        // A charge request that was still travelling through a slow network lands now: refused
        assertThat(chargeDirectly(id)).isEqualTo(409);
        assertThat(Environment.PAYMENT.charges().get(id.toString()).status()).isEqualTo("CANCELLED");
    }

    @Test
    void anOrderStillInsideItsRequestIsLeftAlone() {
        UUID id = openOrder("PENDING", 1);

        reconciler.reconcileOnce();

        assertThat(status(id)).isEqualTo("PENDING");
        assertThat(Environment.PAYMENT.charges()).isEmpty();
    }

    private int chargeDirectly(UUID id) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + Environment.PAYMENT.port() + "/payments"))
                .header("Idempotency-Key", id.toString())
                .POST(HttpRequest.BodyPublishers.ofString("{\"orderId\":\"" + id + "\",\"amountCents\":4999}"))
                .build();
        try (HttpClient http = HttpClient.newHttpClient()) {
            return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }
}
