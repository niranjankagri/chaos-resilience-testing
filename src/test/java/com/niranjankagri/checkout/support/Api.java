package com.niranjankagri.checkout.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The client's view of the checkout service: plain HTTP, as a shop front-end would call it. */
public final class Api {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** One answer of the service, with how long it took. */
    public record Answer(int status, JsonNode body, long millis) {

        /** The order status in the body, or "" when the body is not an order. */
        public String orderStatus() {
            return body != null && body.has("status") ? body.get("status").asString() : "";
        }

        /** The order id in the body. */
        public UUID orderId() {
            return UUID.fromString(body.get("id").asString());
        }
    }

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final String base;

    public Api(int port) {
        this.base = "http://localhost:" + port;
    }

    /** {@code POST /orders} with this Idempotency-Key. */
    public Answer placeOrder(String requestKey, String sku, int quantity) {
        String body = "{\"customerId\":\"c-1\",\"sku\":\"" + sku + "\",\"quantity\":" + quantity + "}";
        return send(HttpRequest.newBuilder(URI.create(base + "/orders"))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", requestKey)
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    /** {@code GET /products}. */
    public Answer products() {
        return send(HttpRequest.newBuilder(URI.create(base + "/products")).GET());
    }

    /** {@code GET} of any path. */
    public Answer get(String path) {
        return send(HttpRequest.newBuilder(URI.create(base + path)).GET());
    }

    private Answer send(HttpRequest.Builder request) {
        long start = System.nanoTime();
        try {
            HttpResponse<String> response = http.send(request.timeout(Duration.ofSeconds(10)).build(),
                    HttpResponse.BodyHandlers.ofString());
            long millis = (System.nanoTime() - start) / 1_000_000;
            JsonNode body = response.body().isBlank() ? null : JSON.readTree(response.body());
            return new Answer(response.statusCode(), body, millis);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
