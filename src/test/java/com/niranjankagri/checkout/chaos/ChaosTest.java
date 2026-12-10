package com.niranjankagri.checkout.chaos;

import static org.assertj.core.api.Assertions.assertThat;

import com.niranjankagri.checkout.resilience.DependencyPolicy;
import com.niranjankagri.checkout.resilience.ResilienceEvents;
import com.niranjankagri.checkout.support.CheckoutTest;
import com.niranjankagri.checkout.support.Environment;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Base class of the chaos scenarios. One scenario:
 *
 * <ol>
 *   <li>warms the service up with 60 orders, then starts again from clean data (a cold JVM and new
 *       connections would otherwise make the baseline look like a fault);
 *   <li>runs the load through baseline, fault and recovery (LoadDriver);
 *   <li>waits until the reconciler has finished every open order (at most 30 s);
 *   <li>checks the scenario's hypotheses and the data invariants;
 *   <li>writes the result to {@code target/chaos-results/<id>.json} and rebuilds the HTML report, also when a
 *       check failed;
 *   <li>fails the test if any check failed.
 * </ol>
 */
@Tag("chaos")
public abstract class ChaosTest extends CheckoutTest {

    static final Path RESULTS = Path.of("target", "chaos-results");
    static final Path REPORT = Path.of("target", "chaos-report");

    @Autowired
    ResilienceEvents events;

    @Autowired
    List<DependencyPolicy> policies;

    @BeforeEach
    void resetPolicies() {
        policies.forEach(DependencyPolicy::reset);
        events.clear();
    }

    /** Runs the scenario and checks it. */
    protected ScenarioResult run(Scenario scenario, Function<Outcome, List<Check>> hypotheses) throws Exception {
        warmUp();
        LoadDriver.Run run = new LoadDriver(api).run(scenario);
        Environment.healAll();
        Awaitility.await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(250)).until(() ->
                jdbc.sql("SELECT COUNT(*) FROM orders WHERE status IN ('PENDING', 'PAYMENT_PENDING') OR release_pending")
                        .query(Integer.class).single() == 0);

        List<PhaseStats> phases = new ArrayList<>();
        for (String kind : List.of("order", "products")) {
            List<Sample> ofKind = run.samples().stream().filter(s -> s.kind().equals(kind)).toList();
            if (ofKind.isEmpty()) {
                continue;
            }
            phases.add(PhaseStats.of("baseline", kind, phase(ofKind, run, "baseline")));
            phases.add(PhaseStats.of("fault", kind, phase(ofKind, run, "fault")));
            phases.add(PhaseStats.of("recovery", kind, phase(ofKind, run, "recovery")));
        }
        Map<String, Integer> byStatus = new LinkedHashMap<>();
        jdbc.sql("SELECT status, COUNT(*) AS n FROM orders GROUP BY status ORDER BY status")
                .query((row, i) -> byStatus.put(row.getString("status"), row.getInt("n"))).list();
        int attempts = Environment.PAYMENT.attempts().values().stream().mapToInt(Integer::intValue).sum();
        int captured = (int) Environment.PAYMENT.charges().values().stream().filter(c -> "CAPTURED".equals(c.status())).count();
        List<ScenarioResult.TimedEvent> timed = events.all().stream()
                .map(e -> ScenarioResult.TimedEvent.of(e, run.startEpochMillis())).toList();
        long recovery = recoveryMillis(run);

        Outcome outcome = new Outcome(phases, recovery, timed, attempts, captured, byStatus);
        List<Check> checks = new ArrayList<>();
        PhaseStats baseline = outcome.phase("baseline", "order");
        checks.add(Check.hypothesis("Before the fault every order is confirmed", baseline.confirmed() == baseline.requests(),
                baseline.confirmed() + " of " + baseline.requests() + ", p95 " + baseline.p95Millis() + " ms"));
        checks.addAll(hypotheses.apply(outcome));
        checks.addAll(Invariants.check(jdbc, Environment.PAYMENT, Environment.INVENTORY, run.samples()));

        ScenarioResult result = new ScenarioResult(scenario.id(), scenario.title(), scenario.fault(),
                scenario.ordersPerSecond(), run.faultStartMillis(), run.faultEndMillis(), scenario.totalMillis(), recovery,
                phases, byStatus, attempts, captured, compact(timed), checks, timeline(run));
        Results.write(RESULTS, result);
        ChaosReport.write(RESULTS, REPORT);

        assertThat(checks).as("checks of " + scenario.id()).allMatch(Check::passed);
        return result;
    }

    /** 60 orders, 6 at a time, then everything back to a clean start. */
    private void warmUp() throws InterruptedException {
        List<Thread> threads = new ArrayList<>();
        for (int t = 0; t < 6; t++) {
            threads.add(Thread.ofVirtual().start(() -> {
                for (int i = 0; i < 10; i++) {
                    api.placeOrder("warm-up-" + java.util.UUID.randomUUID(), "KB-01", 1);
                }
            }));
        }
        for (Thread thread : threads) {
            thread.join();
        }
        cleanStart();
        resetPolicies();
    }

    /**
     * The requests of one phase, by what they overlapped: baseline = finished before the fault was injected;
     * recovery = sent after it was removed; fault = everything in between, including requests that were
     * already in flight when the fault started (they can be hit by it).
     */
    static List<Sample> phase(List<Sample> samples, LoadDriver.Run run, String phase) {
        return samples.stream().filter(s -> {
            boolean baseline = s.startMillis() + s.millis() < run.faultStartMillis();
            boolean recovery = s.startMillis() >= run.faultEndMillis();
            return switch (phase) {
                case "baseline" -> baseline;
                case "recovery" -> recovery;
                default -> !baseline && !recovery;
            };
        }).toList();
    }

    /**
     * From the end of the fault until the service is healthy again: the start of the first order after which
     * every order was confirmed. 0 when nothing failed after the fault ended; -1 when the last order still failed.
     */
    static long recoveryMillis(LoadDriver.Run run) {
        List<Sample> after = run.samples().stream()
                .filter(s -> "order".equals(s.kind()) && s.startMillis() >= run.faultEndMillis()).toList();
        int lastBad = -1;
        for (int i = 0; i < after.size(); i++) {
            if (!after.get(i).confirmed()) {
                lastBad = i;
            }
        }
        if (lastBad < 0) {
            return 0;
        }
        if (lastBad == after.size() - 1) {
            return -1;
        }
        return after.get(lastBad + 1).startMillis() - run.faultEndMillis();
    }

    /** Order answers per second: [second, confirmed, accepted, failed, other]. */
    private static List<int[]> timeline(LoadDriver.Run run) {
        Map<Integer, int[]> seconds = new java.util.TreeMap<>();
        for (Sample s : run.samples()) {
            if (!"order".equals(s.kind())) {
                continue;
            }
            int second = (int) (s.startMillis() / 1000);
            int[] row = seconds.computeIfAbsent(second, k -> new int[] {k, 0, 0, 0, 0});
            switch (s.status()) {
                case 201 -> row[1]++;
                case 202 -> row[2]++;
                case 503 -> row[3]++;
                default -> row[4]++;
            }
        }
        return List.copyOf(seconds.values());
    }

    /** Circuit changes in full; refusals and retries only as their first occurrence per second, to keep the file small. */
    private static List<ScenarioResult.TimedEvent> compact(List<ScenarioResult.TimedEvent> events) {
        List<ScenarioResult.TimedEvent> kept = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (ScenarioResult.TimedEvent e : events) {
            if ("circuit".equals(e.type()) || seen.add(e.dependency() + e.type() + e.atMillis() / 1000)) {
                kept.add(e);
            }
        }
        return kept;
    }
}
