package com.niranjankagri.checkout.fakes;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.JsonNode;

/**
 * A fake inventory service with real stock: {@code POST /reservations} (idempotent by key) and
 * {@code DELETE /reservations/{key}}.
 *
 * <p>Fault injection that does not need the network: {@link #failEvery(int)} answers 503 to every n-th
 * reservation request, the same requests on every run.
 */
public final class FakeInventory extends FakeServer {

    /** One held reservation. */
    public record Held(String sku, int quantity) {
    }

    private final Map<String, Integer> stock = new HashMap<>();
    private final Map<String, Held> reservations = new HashMap<>();
    private final AtomicInteger requests = new AtomicInteger();
    private volatile int failEvery;

    public FakeInventory() {
        super("/reservations");
        reset();
    }

    /** Back to the starting stock, no reservations, no faults. */
    public synchronized void reset() {
        stock.clear();
        stock.put("KB-01", 100_000);
        stock.put("MS-01", 100_000);
        stock.put("MN-27", 2);
        reservations.clear();
        requests.set(0);
        failEvery = 0;
    }

    /** Answers 503 to every n-th reservation request (0 switches it off). */
    public void failEvery(int n) {
        failEvery = n;
    }

    /** The reservations held now, by order id. */
    public synchronized Map<String, Held> reservations() {
        return Map.copyOf(reservations);
    }

    /** Holds stock for a key directly, as if a reservation request had arrived (for test setup). */
    public void hold(String key, String sku, int quantity) {
        reserve(key, sku, quantity);
    }

    /** Reservation requests received (including repeated and failed ones). */
    public int requests() {
        return requests.get();
    }

    @Override
    protected void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if ("POST".equals(exchange.getRequestMethod()) && "/reservations".equals(path)) {
            int number = requests.incrementAndGet();
            if (failEvery > 0 && number % failEvery == 0) {
                send(exchange, 503, "{\"error\":\"try again\"}");
                return;
            }
            JsonNode body = body(exchange);
            String key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
            send(exchange, reserve(key, body.get("sku").asString(), body.get("quantity").asInt()), "{}");
        } else if ("DELETE".equals(exchange.getRequestMethod()) && path.startsWith("/reservations/")) {
            release(path.substring("/reservations/".length()));
            send(exchange, 204, null);
        } else {
            send(exchange, 404, "{}");
        }
    }

    private synchronized int reserve(String key, String sku, int quantity) {
        if (reservations.containsKey(key)) {
            return 200;
        }
        int available = stock.getOrDefault(sku, 0);
        if (available < quantity) {
            return 409;
        }
        stock.put(sku, available - quantity);
        reservations.put(key, new Held(sku, quantity));
        return 201;
    }

    private synchronized void release(String key) {
        Held held = reservations.remove(key);
        if (held != null) {
            stock.merge(held.sku(), held.quantity(), Integer::sum);
        }
    }
}
