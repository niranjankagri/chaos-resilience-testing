package com.niranjankagri.checkout.order;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Stores orders in PostgreSQL. */
@Repository
public class OrderRepository {

    private static final String COLUMNS =
            "id, request_key, customer_id, sku, quantity, amount_cents, status, payment_id, reason, release_pending, created_at";

    private final JdbcClient jdbc;

    public OrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Stores a new order.
     *
     * @throws org.springframework.dao.DuplicateKeyException when an order with the same request key exists
     */
    public void insert(Order order) {
        jdbc.sql("INSERT INTO orders (" + COLUMNS + ", updated_at) VALUES (:id, :requestKey, :customerId, :sku,"
                        + " :quantity, :amountCents, :status, :paymentId, :reason, :releasePending, :createdAt, :now)")
                .param("id", order.id())
                .param("requestKey", order.requestKey())
                .param("customerId", order.customerId())
                .param("sku", order.sku())
                .param("quantity", order.quantity())
                .param("amountCents", order.amountCents())
                .param("status", order.status().name())
                .param("paymentId", order.paymentId())
                .param("reason", order.reason())
                .param("releasePending", order.releasePending())
                .param("createdAt", Timestamp.from(order.createdAt()))
                .param("now", Timestamp.from(Instant.now()))
                .update();
    }

    /** Stores the new state of an order. */
    public void update(Order order) {
        jdbc.sql("UPDATE orders SET status = :status, payment_id = :paymentId, reason = :reason,"
                        + " release_pending = :releasePending, updated_at = :now WHERE id = :id")
                .param("id", order.id())
                .param("status", order.status().name())
                .param("paymentId", order.paymentId())
                .param("reason", order.reason())
                .param("releasePending", order.releasePending())
                .param("now", Timestamp.from(Instant.now()))
                .update();
    }

    /** The stock of the order is back: nothing left to release. */
    public void releaseDone(UUID id) {
        jdbc.sql("UPDATE orders SET release_pending = FALSE WHERE id = :id").param("id", id).update();
    }

    /** The order placed with this Idempotency-Key, if any. */
    public Optional<Order> findByRequestKey(String requestKey) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM orders WHERE request_key = :key")
                .param("key", requestKey)
                .query(OrderRepository::map)
                .optional();
    }

    /** One order. */
    public Optional<Order> find(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM orders WHERE id = :id").param("id", id).query(OrderRepository::map).optional();
    }

    /** Unfinished orders that have not changed since {@code before}: their request is long over. */
    public List<Order> findStale(Instant before) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM orders WHERE status IN ('PENDING', 'PAYMENT_PENDING')"
                        + " AND updated_at < :before ORDER BY updated_at")
                .param("before", Timestamp.from(before))
                .query(OrderRepository::map)
                .list();
    }

    /** Finished orders whose stock may still be held. */
    public List<Order> findReleasePending() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM orders WHERE release_pending ORDER BY updated_at")
                .query(OrderRepository::map)
                .list();
    }

    private static Order map(ResultSet row, int number) throws SQLException {
        return new Order(row.getObject("id", UUID.class), row.getString("request_key"), row.getString("customer_id"),
                row.getString("sku"), row.getInt("quantity"), row.getLong("amount_cents"),
                OrderStatus.valueOf(row.getString("status")), row.getString("payment_id"), row.getString("reason"),
                row.getBoolean("release_pending"), row.getTimestamp("created_at").toInstant());
    }
}
