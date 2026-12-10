package com.niranjankagri.checkout.chaos;

import static com.niranjankagri.checkout.chaos.Check.hypothesis;

import com.niranjankagri.checkout.support.Environment;
import eu.rekawek.toxiproxy.model.ToxicDirection;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Faults on the way to the payment provider. The provider matters most: a wrong answer here costs a
 * customer money or the shop a sale.
 */
class PaymentChaosTest extends ChaosTest {

    @Test
    void slowButWithinTheTimeout() throws Exception {
        Scenario scenario = Scenario.of("payment-1-slow-within-timeout",
                "Payment provider slow, but within the timeout",
                "every payment answer delayed by 300 ms (the timeout is 800 ms)",
                () -> Environment.PAYMENT_PROXY.toxics().latency("slow", ToxicDirection.DOWNSTREAM, 300),
                () -> Environment.PAYMENT_PROXY.toxics().get("slow").remove());

        run(scenario, outcome -> List.of(
                hypothesis("Every order is still confirmed: slower, not broken",
                        outcome.faultOrders().confirmed() == outcome.faultOrders().requests(),
                        outcome.faultOrders().confirmed() + " of " + outcome.faultOrders().requests()),
                hypothesis("p95 stays under the 800 ms payment timeout", outcome.faultOrders().p95Millis() < 800,
                        "p95 " + outcome.faultOrders().p95Millis() + " ms"),
                hypothesis("The circuit stays closed: slow is not failing", !outcome.circuitOpened("payment"),
                        outcome.count("payment", "circuit") + " circuit changes")));
    }

    @Test
    void slowerThanTheTimeout() throws Exception {
        Scenario scenario = Scenario.of("payment-2-slower-than-timeout",
                "Payment provider slower than the timeout",
                "every payment answer delayed by 1,500 ms (the timeout is 800 ms)",
                () -> Environment.PAYMENT_PROXY.toxics().latency("slow", ToxicDirection.DOWNSTREAM, 1500),
                () -> Environment.PAYMENT_PROXY.toxics().get("slow").remove());

        run(scenario, outcome -> List.of(
                hypothesis("The payment circuit opens during the fault", outcome.circuitOpened("payment"),
                        outcome.count("payment", "refused-open-circuit") + " calls refused by the open circuit"),
                hypothesis("Once refused, customers get their 503 fast: p95 under 200 ms",
                        outcome.faultOrders().failedP95Millis() < 200,
                        "p95 of the 503 answers " + outcome.faultOrders().failedP95Millis() + " ms"),
                hypothesis("Charges whose answer was lost end as CONFIRMED orders, not as lost money",
                        outcome.charges() == outcome.orders("CONFIRMED"),
                        outcome.charges() + " charges, " + outcome.orders("CONFIRMED") + " confirmed orders"),
                hypothesis("The service is healthy again within 5 s of the fault ending",
                        outcome.recoveryMillis() >= 0 && outcome.recoveryMillis() <= 5000,
                        "recovered after " + outcome.recoveryMillis() + " ms")));
    }

    @Test
    void outage() throws Exception {
        Scenario scenario = Scenario.of("payment-3-outage",
                "Payment provider unreachable",
                "the connection to the payment provider is cut (proxy disabled)",
                Environment.PAYMENT_PROXY::disable,
                Environment.PAYMENT_PROXY::enable);

        run(scenario, outcome -> List.of(
                hypothesis("The payment circuit opens during the outage", outcome.circuitOpened("payment"),
                        outcome.count("payment", "refused-open-circuit") + " calls refused by the open circuit"),
                hypothesis("Customers get a fast 503 instead of waiting: p95 under 200 ms",
                        outcome.faultOrders().failedP95Millis() < 200,
                        "p95 of the 503 answers " + outcome.faultOrders().failedP95Millis() + " ms"),
                hypothesis("No charge was made during the outage that is not on a confirmed order",
                        outcome.charges() == outcome.orders("CONFIRMED"),
                        outcome.charges() + " charges, " + outcome.orders("CONFIRMED") + " confirmed orders"),
                hypothesis("The service is healthy again within 5 s of the connection coming back",
                        outcome.recoveryMillis() >= 0 && outcome.recoveryMillis() <= 5000,
                        "recovered after " + outcome.recoveryMillis() + " ms")));
    }

    @Test
    void answersLost() throws Exception {
        Scenario scenario = Scenario.of("payment-4-answers-lost",
                "Payment answers lost after the charge",
                "the provider receives every request and charges, but the connection closes before the answer gets back",
                () -> Environment.PAYMENT_PROXY.toxics().limitData("lose-answers", ToxicDirection.DOWNSTREAM, 0),
                () -> Environment.PAYMENT_PROXY.toxics().get("lose-answers").remove());

        run(scenario, outcome -> List.of(
                hypothesis("The service retried charges with the same key: more charge requests than charges",
                        outcome.chargeAttempts() > outcome.charges(),
                        outcome.chargeAttempts() + " charge requests, " + outcome.charges() + " charges"),
                hypothesis("No retry charged a customer twice: one charge per confirmed order",
                        outcome.charges() == outcome.orders("CONFIRMED"),
                        outcome.charges() + " charges, " + outcome.orders("CONFIRMED") + " confirmed orders"),
                hypothesis("The payment circuit opens during the fault", outcome.circuitOpened("payment"),
                        outcome.count("payment", "refused-open-circuit") + " calls refused by the open circuit"),
                hypothesis("The service is healthy again within 5 s of the fault ending",
                        outcome.recoveryMillis() >= 0 && outcome.recoveryMillis() <= 5000,
                        "recovered after " + outcome.recoveryMillis() + " ms")));
    }

    @Test
    void slowProviderUnderHeavierLoad() throws Exception {
        Scenario scenario = Scenario.of("payment-5-bulkhead",
                        "Slow payment provider under heavier load: the bulkhead",
                        "every payment answer delayed by 500 ms at 30 orders/s, with catalog reads alongside",
                        () -> Environment.PAYMENT_PROXY.toxics().latency("slow", ToxicDirection.DOWNSTREAM, 500),
                        () -> Environment.PAYMENT_PROXY.toxics().get("slow").remove())
                .withOrdersPerSecond(30)
                .withProductReads(10);

        run(scenario, outcome -> List.of(
                hypothesis("The bulkhead refuses payment calls over its limit of 10 (about 16 would be in flight)",
                        outcome.count("payment", "refused-bulkhead-full") > 0,
                        outcome.count("payment", "refused-bulkhead-full") + " calls refused"),
                hypothesis("A refused order gets its 503 fast: p95 under 200 ms",
                        outcome.faultOrders().failedP95Millis() < 200,
                        "p95 of the 503 answers " + outcome.faultOrders().failedP95Millis() + " ms"),
                hypothesis("The circuit stays closed: a full bulkhead is not the provider failing",
                        !outcome.circuitOpened("payment"), outcome.count("payment", "circuit") + " circuit changes"),
                hypothesis("The catalog, which needs no payment, stays fast: p95 under 100 ms",
                        outcome.phase("fault", "products").p95Millis() < 100
                                && outcome.phase("fault", "products").confirmed() == outcome.phase("fault", "products").requests(),
                        outcome.phase("fault", "products").confirmed() + " of " + outcome.phase("fault", "products").requests()
                                + " reads OK, p95 " + outcome.phase("fault", "products").p95Millis() + " ms")));
    }
}
