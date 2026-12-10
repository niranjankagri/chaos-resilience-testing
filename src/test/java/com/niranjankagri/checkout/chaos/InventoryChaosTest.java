package com.niranjankagri.checkout.chaos;

import static com.niranjankagri.checkout.chaos.Check.hypothesis;

import com.niranjankagri.checkout.support.Environment;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Faults at the inventory service. */
class InventoryChaosTest extends ChaosTest {

    @Test
    void flakyAnswers() throws Exception {
        Scenario scenario = Scenario.of("inventory-1-flaky",
                "Inventory service failing every third request",
                "the inventory service answers 503 to every third reservation request (the same requests on every run)",
                () -> Environment.INVENTORY.failEvery(3),
                () -> Environment.INVENTORY.failEvery(0));

        // One retry cannot hide every failure under concurrent load: another order's request can take the
        // "good" slot between an attempt and its retry, so roughly 1 in 9 orders fail twice. First run: 115 of 122.
        run(scenario, outcome -> List.of(
                hypothesis("One retry turns 1 failure in 3 into roughly 1 in 9: at least 80 % of orders confirmed",
                        outcome.faultOrders().confirmed() >= 0.8 * outcome.faultOrders().requests(),
                        outcome.faultOrders().confirmed() + " of " + outcome.faultOrders().requests()),
                hypothesis("An order the retry could not save gets a 503 (nothing charged, stock back)",
                        outcome.faultOrders().confirmed() + outcome.faultOrders().failed() == outcome.faultOrders().requests(),
                        outcome.faultOrders().failed() + " answered 503, " + outcome.faultOrders().other() + " other"),
                hypothesis("Reservations were retried", outcome.count("inventory", "retry") > 0,
                        outcome.count("inventory", "retry") + " retries"),
                hypothesis("The circuit stays closed: failures stay under its 50 % threshold",
                        !outcome.circuitOpened("inventory"), outcome.count("inventory", "circuit") + " circuit changes")));
    }
}
