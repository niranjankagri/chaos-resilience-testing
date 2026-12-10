package com.niranjankagri.checkout.order;

import com.niranjankagri.checkout.catalog.Product;
import com.niranjankagri.checkout.catalog.ProductRepository;
import com.niranjankagri.checkout.dependency.DependencyUnavailableException;
import com.niranjankagri.checkout.inventory.InventoryClient;
import com.niranjankagri.checkout.inventory.Reservation;
import com.niranjankagri.checkout.payment.Charge;
import com.niranjankagri.checkout.payment.PaymentClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * Places an order: store it, reserve the stock, charge the customer, store the outcome.
 *
 * <p>The order is stored <em>before</em> any dependency is called, so whatever fails later there is a row
 * the reconciler can find. Every failure ends in a defined state:
 *
 * <ul>
 *   <li>inventory gives no answer: FAILED, and the reservation (which may exist) goes back;
 *   <li>the charge was certainly not made (refused connection, open circuit, full bulkhead): FAILED, stock back;
 *   <li>the charge may have been made (timeout, lost answer): PAYMENT_PENDING, never "failed", because telling
 *       the customer it failed after taking the money is the worst outcome;
 *   <li>the database fails after the charge: the order stays PENDING and the reconciler finishes it.
 * </ul>
 */
@Service
public class OrderService {

    private static final Logger LOG = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orders;
    private final ProductRepository products;
    private final InventoryClient inventory;
    private final PaymentClient payment;

    public OrderService(OrderRepository orders, ProductRepository products, InventoryClient inventory,
                        PaymentClient payment) {
        this.orders = orders;
        this.products = products;
        this.inventory = inventory;
        this.payment = payment;
    }

    /**
     * Places the order, or returns the one already placed with the same request key.
     *
     * @throws UnknownProductException for an unknown SKU
     * @throws org.springframework.dao.DataAccessException when the database is not available
     */
    public Order place(String requestKey, PlaceOrder request) {
        var existing = orders.findByRequestKey(requestKey);
        if (existing.isPresent()) {
            return existing.get();
        }
        Product product = products.find(request.sku()).orElseThrow(() -> new UnknownProductException(request.sku()));
        Order order = Order.pending(requestKey, request.customerId(), product.sku(), request.quantity(),
                product.priceCents() * request.quantity());
        try {
            orders.insert(order);
        } catch (DuplicateKeyException sameRequestAtTheSameTime) {
            return orders.findByRequestKey(requestKey).orElseThrow();
        }
        return finish(reserveAndCharge(order));
    }

    private Order reserveAndCharge(Order order) {
        try {
            if (inventory.reserve(order.id(), order.sku(), order.quantity()) == Reservation.OUT_OF_STOCK) {
                return order.rejected("out of stock");
            }
        } catch (DependencyUnavailableException e) {
            return order.failed("inventory unavailable");
        }
        try {
            Charge charge = payment.charge(order.id(), order.amountCents());
            return switch (charge.status()) {
                case CAPTURED -> order.confirmed(charge.paymentId());
                case DECLINED -> order.rejected("payment declined");
                // CANCELLED or NOT_FOUND as the answer to a charge: the provider did not take the money
                case CANCELLED, NOT_FOUND -> order.failed("payment not taken");
            };
        } catch (DependencyUnavailableException e) {
            return e.maybeProcessed() ? order.paymentPending() : order.failed("payment unavailable");
        }
    }

    /** Stores the outcome, then gives back the stock of an order that will not be completed. */
    Order finish(Order order) {
        orders.update(order);
        if (order.releasePending()) {
            try {
                inventory.release(order.id());
                orders.releaseDone(order.id());
            } catch (DependencyUnavailableException e) {
                LOG.info("Order {}: stock not released yet ({}); the reconciler will retry", order.id(), e.getMessage());
            }
        }
        return order;
    }
}
