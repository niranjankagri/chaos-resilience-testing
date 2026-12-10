package com.niranjankagri.checkout.chaos;

import com.niranjankagri.checkout.resilience.ResilienceEvents;
import java.util.List;
import java.util.Map;

/**
 * Everything one scenario produced: written as JSON for the report.
 *
 * @param id              file name
 * @param title           one line
 * @param fault           what was broken
 * @param ordersPerSecond load
 * @param faultStartMillis when the fault started (ms since start)
 * @param faultEndMillis  when it stopped
 * @param totalMillis     scenario length
 * @param recoveryMillis  from the end of the fault until every following order was confirmed; -1 when it never was
 * @param phases          answers per phase and kind of request
 * @param ordersByStatus  final order states after reconciliation
 * @param chargeAttempts  charge requests the provider received
 * @param charges         charges the provider captured
 * @param events          circuit breaker changes and refusals, in ms since start
 * @param checks          hypotheses and invariants
 * @param timeline        order answers per second: second, confirmed, accepted, failed, other
 */
public record ScenarioResult(String id, String title, String fault, int ordersPerSecond, long faultStartMillis,
                             long faultEndMillis, long totalMillis, long recoveryMillis, List<PhaseStats> phases,
                             Map<String, Integer> ordersByStatus, int chargeAttempts, int charges, List<TimedEvent> events,
                             List<Check> checks, List<int[]> timeline) {

    /** A resilience event relative to the scenario start. */
    public record TimedEvent(long atMillis, String dependency, String type, String detail) {

        static TimedEvent of(ResilienceEvents.Event e, long startEpochMillis) {
            return new TimedEvent(e.at().toEpochMilli() - startEpochMillis, e.dependency(), e.type(), e.detail());
        }
    }

    /** True when every check held. */
    public boolean passed() {
        return checks.stream().allMatch(Check::passed);
    }
}
