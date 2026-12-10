package com.niranjankagri.checkout.fakes;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The common part of the two fake dependencies: a JDK HTTP server on a free port, one virtual thread per
 * request, and JSON in and out. The fakes run inside the test JVM, so a test can read their state directly
 * (which reservations exist, which charges were taken) and check it against the orders.
 */
public abstract class FakeServer implements AutoCloseable {

    protected static final JsonMapper JSON = JsonMapper.builder().build();

    static {
        // The JDK server writes headers and body separately; with Nagle's algorithm on, the body then waits for
        // the peer's delayed ACK, about 40 ms per answer. Measured: an order took ~110 ms instead of ~30 ms.
        System.setProperty("sun.net.httpserver.nodelay", "true");
    }

    private final HttpServer server;

    protected FakeServer(String context) {
        try {
            server = HttpServer.create(new InetSocketAddress("0.0.0.0", 0), 100);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext(context, exchange -> {
            try (exchange) {
                handle(exchange);
            } catch (RuntimeException e) {
                send(exchange, 500, "{\"error\":\"" + e.getClass().getSimpleName() + "\"}");
            }
        });
        server.start();
    }

    /** The port the fake listens on. */
    public int port() {
        return server.getAddress().getPort();
    }

    /** Handles one request. */
    protected abstract void handle(HttpExchange exchange) throws IOException;

    protected static JsonNode body(HttpExchange exchange) throws IOException {
        return JSON.readTree(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
    }

    protected static void send(HttpExchange exchange, int status, String json) throws IOException {
        if (json == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
