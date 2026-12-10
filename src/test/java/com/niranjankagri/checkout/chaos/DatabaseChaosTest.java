package com.niranjankagri.checkout.chaos;

import static com.niranjankagri.checkout.chaos.Check.hypothesis;

import com.niranjankagri.checkout.support.Environment;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Faults between the service and PostgreSQL. */
class DatabaseChaosTest extends ChaosTest {

    @Test
    void outage() throws Exception {
        Scenario scenario = Scenario.of("database-1-outage",
                "Database unreachable",
                "the connection to PostgreSQL is cut (proxy disabled): open connections break, new ones fail",
                Environment.DATABASE_PROXY::disable,
                Environment.DATABASE_PROXY::enable);

        run(scenario, outcome -> List.of(
                hypothesis("Customers get a 503 within 1 s, not a hanging request: p95 of the 503 answers",
                        outcome.faultOrders().failedP95Millis() < 1000,
                        "p95 of the 503 answers " + outcome.faultOrders().failedP95Millis() + " ms"),
                hypothesis("Orders charged just before the cut, whose result could not be stored, end CONFIRMED",
                        outcome.charges() == outcome.orders("CONFIRMED"),
                        outcome.charges() + " charges, " + outcome.orders("CONFIRMED") + " confirmed orders"),
                // Not 5 s as for the HTTP dependencies: while the database is down, HikariCP retries new connections
                // with a back-off that doubles up to 5 s (hard-coded in HikariCP 7.1). The next attempt after the
                // database is back can therefore be up to 5 s away. Measured: 4.0 and 4.3 s.
                hypothesis("The service is healthy again within 6 s of the connection coming back (HikariCP's 5 s back-off cap + 1 s)",
                        outcome.recoveryMillis() >= 0 && outcome.recoveryMillis() <= 6000,
                        "recovered after " + outcome.recoveryMillis() + " ms")));
    }
}
