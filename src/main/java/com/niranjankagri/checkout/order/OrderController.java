package com.niranjankagri.checkout.order;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /orders} and {@code GET /orders/{id}}. The HTTP status tells the client what to do next:
 *
 * <ul>
 *   <li>201 CONFIRMED: done;
 *   <li>202 PENDING or PAYMENT_PENDING: accepted, outcome later (poll the order);
 *   <li>409 REJECTED: do not retry;
 *   <li>503 FAILED: nothing was charged, retry after the Retry-After seconds.
 * </ul>
 */
@RestController
public class OrderController {

    private final OrderService service;
    private final OrderRepository orders;

    public OrderController(OrderService service, OrderRepository orders) {
        this.service = service;
        this.orders = orders;
    }

    @PostMapping("/orders")
    public ResponseEntity<Order> place(@RequestHeader("Idempotency-Key") String requestKey,
                                       @RequestBody PlaceOrder request) {
        return respond(service.place(requestKey, request));
    }

    @GetMapping("/orders/{id}")
    public ResponseEntity<Order> get(@PathVariable UUID id) {
        return orders.find(id).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    static ResponseEntity<Order> respond(Order order) {
        return switch (order.status()) {
            case CONFIRMED -> ResponseEntity.status(HttpStatus.CREATED).body(order);
            case PENDING, PAYMENT_PENDING -> ResponseEntity.status(HttpStatus.ACCEPTED).body(order);
            case REJECTED -> ResponseEntity.status(HttpStatus.CONFLICT).body(order);
            case FAILED -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After", "2").body(order);
        };
    }
}
