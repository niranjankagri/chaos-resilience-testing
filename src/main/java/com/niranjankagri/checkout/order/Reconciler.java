package com.niranjankagri.checkout.order;

import com.niranjankagri.checkout.CheckoutSettings;
import com.niranjankagri.checkout.dependency.DependencyUnavailableException;
import com.niranjankagri.checkout.inventory.InventoryClient;
import com.niranjankagri.checkout.payment.Charge;
import com.niranjankagri.checkout.payment.PaymentClient;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Finishes what a failure left open. Runs every few seconds and looks at two kinds of order:
 *
 * <ol>
 *   <li><b>Unfinished orders</b> (PENDING, PAYMENT_PENDING) that have not changed for {@code settle-after}:
 *       their request is long over, so nobody else will finish them. It asks the payment provider what
 *       happened to the charge. Captured: CONFIRMED. Unknown to the provider: it <em>cancels</em> the key
 *       first, so a charge request still on its way through a slow network is refused when it lands, and
 *       only then marks the order FAILED and gives the stock back. Without the cancel, a late charge could
 *       take money for an order the customer was told had failed.
 *   <li><b>Finished orders whose stock may still be held</b>: it releases it again (release is idempotent).
 * </ol>
 *
 * When a dependency or the database is still down, it leaves the order and tries again next round.
 */
@Component
public class Reconciler {

    private static final Logger LOG = LoggerFactory.getLogger(Reconciler.class);

    private final OrderRepository orders;
    private final OrderService service;
    private final PaymentClient payment;
    private final InventoryClient inventory;
    private final Duration settleAfter;

    public Reconciler(OrderRepository orders, OrderService service, PaymentClient payment, InventoryClient inventory,
                      CheckoutSettings settings) {
        this.orders = orders;
        this.service = service;
        this.payment = payment;
        this.inventory = inventory;
        this.settleAfter = settings.reconcile().settleAfter();
    }

    /** The scheduled run. Never throws: a failed round is simply repeated. */
    @Scheduled(fixedDelayString = "${checkout.reconcile.interval}", initialDelayString = "${checkout.reconcile.interval}")
    public void run() {
        try {
            reconcileOnce();
        } catch (DataAccessException | DependencyUnavailableException e) {
            LOG.info("Reconciliation postponed: {}", e.getMessage());
        }
    }

    /** One round. Public so a test can run it at a known moment. */
    public void reconcileOnce() {
        for (Order order : orders.findStale(Instant.now().minus(settleAfter))) {
            settle(order);
        }
        for (Order order : orders.findReleasePending()) {
            try {
                inventory.release(order.id());
                orders.releaseDone(order.id());
            } catch (DependencyUnavailableException e) {
                LOG.info("Order {}: stock still not released ({})", order.id(), e.getMessage());
            }
        }
    }

    private void settle(Order order) {
        try {
            Charge charge = payment.status(order.id());
            Order settled = switch (charge.status()) {
                case CAPTURED -> order.confirmed(charge.paymentId());
                case DECLINED -> order.rejected("payment declined");
                case CANCELLED -> order.failed("payment not taken");
                case NOT_FOUND -> cancelThenFail(order);
            };
            service.finish(settled);
            LOG.info("Order {}: {} -> {}", order.id(), order.status(), settled.status());
        } catch (DependencyUnavailableException e) {
            LOG.info("Order {}: payment provider still unavailable ({})", order.id(), e.getMessage());
        }
    }

    /** Blocks the key at the provider; if the charge landed in the meantime, the order is confirmed after all. */
    private Order cancelThenFail(Order order) {
        Charge cancel = payment.cancel(order.id());
        return cancel.status() == Charge.Status.CAPTURED
                ? order.confirmed(cancel.paymentId())
                : order.failed("payment not taken");
    }
}
