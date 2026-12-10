package com.niranjankagri.checkout.fakes;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A fake payment provider that behaves like a careful real one:
 *
 * <ul>
 *   <li>{@code POST /payments} with an Idempotency-Key: the first request captures, a repeat returns the same
 *       charge (200), so a retry can never charge twice;
 *   <li>{@code GET /payments/{key}}: the charge, or 404;
 *   <li>{@code POST /payments/{key}/cancel}: blocks the key, so a charge request that arrives late is refused
 *       (409); too late if the charge was already captured.
 * </ul>
 *
 * Amounts above {@link #declineAbove(long)} are declined (402).
 */
public final class FakePayment extends FakeServer {

    /** One charge as the provider stores it. */
    public record Stored(String paymentId, long amountCents, String status) {
    }

    private final Map<String, Stored> charges = new HashMap<>();
    private final Map<String, AtomicInteger> attempts = new ConcurrentHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger();
    private volatile long declineAbove = Long.MAX_VALUE;

    public FakePayment() {
        super("/payments");
    }

    /** No charges, no attempts, nothing declined. */
    public synchronized void reset() {
        charges.clear();
        attempts.clear();
        declineAbove = Long.MAX_VALUE;
    }

    /** Declines every charge above this amount. */
    public void declineAbove(long cents) {
        declineAbove = cents;
    }

    /** Every key the provider has seen, with its charge. */
    public synchronized Map<String, Stored> charges() {
        return Map.copyOf(charges);
    }

    /** How many charge requests arrived for each key. More than one means the client retried. */
    public Map<String, Integer> attempts() {
        Map<String, Integer> copy = new HashMap<>();
        attempts.forEach((key, count) -> copy.put(key, count.get()));
        return copy;
    }

    @Override
    protected void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        if ("POST".equals(method) && "/payments".equals(path)) {
            String key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
            long amount = body(exchange).get("amountCents").asLong();
            attempts.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
            Answer answer = charge(key, amount);
            send(exchange, answer.status(), json(answer.charge()));
        } else if ("GET".equals(method) && path.startsWith("/payments/")) {
            Stored stored = find(path.substring("/payments/".length()));
            send(exchange, stored == null ? 404 : 200, stored == null ? "{\"status\":\"NOT_FOUND\"}" : json(stored));
        } else if ("POST".equals(method) && path.startsWith("/payments/") && path.endsWith("/cancel")) {
            Answer answer = cancel(path.substring("/payments/".length(), path.length() - "/cancel".length()));
            send(exchange, answer.status(), json(answer.charge()));
        } else {
            send(exchange, 404, "{}");
        }
    }

    private record Answer(int status, Stored charge) {
    }

    private synchronized Answer charge(String key, long amount) {
        Stored existing = charges.get(key);
        if (existing != null) {
            return new Answer("CANCELLED".equals(existing.status()) ? 409 : 200, existing);
        }
        String status = amount > declineAbove ? "DECLINED" : "CAPTURED";
        Stored stored = new Stored("pay-" + nextId.incrementAndGet(), amount, status);
        charges.put(key, stored);
        return new Answer("DECLINED".equals(status) ? 402 : 201, stored);
    }

    private synchronized Stored find(String key) {
        return charges.get(key);
    }

    private synchronized Answer cancel(String key) {
        Stored existing = charges.get(key);
        if (existing != null && "CAPTURED".equals(existing.status())) {
            return new Answer(409, existing);
        }
        Stored cancelled = new Stored(null, 0, "CANCELLED");
        charges.put(key, cancelled);
        return new Answer(200, cancelled);
    }

    private static String json(Stored stored) {
        return JSON.writeValueAsString(stored);
    }
}
