package com.niranjankagri.checkout.chaos;

import com.niranjankagri.checkout.fakes.FakeInventory;
import com.niranjankagri.checkout.fakes.FakePayment;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * What must be true after every scenario, whatever was broken: the orders in the database, the charges at
 * the payment provider and the reservations at the inventory service tell the same story.
 */
public final class Invariants {

    /** An order as stored. */
    record StoredOrder(String id, String status, long amountCents, String paymentId, int quantity, boolean releasePending) {
    }

    private Invariants() {
    }

    public static List<Check> check(JdbcClient jdbc, FakePayment payment, FakeInventory inventory, List<Sample> samples) {
        List<StoredOrder> orders = jdbc.sql("SELECT CAST(id AS VARCHAR) AS id, status, amount_cents, payment_id, quantity,"
                + " release_pending FROM orders").query(StoredOrder.class).list();
        Map<String, FakePayment.Stored> charges = payment.charges();
        Map<String, FakeInventory.Held> reservations = inventory.reservations();
        List<Check> checks = new ArrayList<>();

        List<StoredOrder> confirmed = orders.stream().filter(o -> "CONFIRMED".equals(o.status())).toList();
        List<String> wrongCharge = confirmed.stream().filter(o -> {
            FakePayment.Stored charge = charges.get(o.id());
            return charge == null || !"CAPTURED".equals(charge.status()) || charge.amountCents() != o.amountCents()
                    || !charge.paymentId().equals(o.paymentId());
        }).map(StoredOrder::id).toList();
        checks.add(Check.invariant("Every confirmed order was charged once, for its amount, with the payment id it stores",
                wrongCharge.isEmpty(), confirmed.size() + " confirmed, " + wrongCharge.size() + " without a matching charge"));

        Set<String> confirmedIds = confirmed.stream().map(StoredOrder::id).collect(Collectors.toSet());
        long chargedWithoutOrder = charges.entrySet().stream()
                .filter(e -> "CAPTURED".equals(e.getValue().status()) && !confirmedIds.contains(e.getKey())).count();
        long captured = charges.values().stream().filter(c -> "CAPTURED".equals(c.status())).count();
        checks.add(Check.invariant("No customer was charged for an order that is not confirmed",
                chargedWithoutOrder == 0, captured + " charges captured, " + chargedWithoutOrder + " without a confirmed order"));

        Set<String> heldFor = new HashSet<>(reservations.keySet());
        boolean stockMatches = heldFor.equals(confirmedIds) && confirmed.stream()
                .allMatch(o -> reservations.get(o.id()).quantity() == o.quantity());
        Set<String> leaked = new HashSet<>(heldFor);
        leaked.removeAll(confirmedIds);
        checks.add(Check.invariant("Stock is held for confirmed orders only, in their quantity",
                stockMatches, heldFor.size() + " reservations, " + leaked.size() + " for orders that are not confirmed"));

        long open = orders.stream().filter(o -> "PENDING".equals(o.status()) || "PAYMENT_PENDING".equals(o.status())
                || o.releasePending()).count();
        checks.add(Check.invariant("Every order ended in a final state, with nothing left to release",
                open == 0, orders.size() + " orders, " + open + " still open"));

        List<Sample> orderSamples = samples.stream().filter(s -> "order".equals(s.kind())).toList();
        long slowest = orderSamples.stream().mapToLong(Sample::millis).max().orElse(0);
        checks.add(Check.invariant("Every order request was answered within 3 s", slowest < 3000,
                "slowest answer " + slowest + " ms"));

        long unexpected = samples.stream().filter(s -> !Set.of(200, 201, 202, 409, 503).contains(s.status())).count();
        checks.add(Check.invariant("No error answers (500) and no request left without an answer", unexpected == 0,
                unexpected + " unexpected of " + samples.size()));
        return checks;
    }
}
