package com.niranjankagri.checkout.chaos;

import java.util.List;

/** What a scenario's hypotheses are checked against. */
public record Outcome(List<PhaseStats> phases, long recoveryMillis, List<ScenarioResult.TimedEvent> events,
                      int chargeAttempts, int charges, java.util.Map<String, Integer> ordersByStatus) {

    /** The stats of one phase and kind. */
    public PhaseStats phase(String phase, String kind) {
        return phases.stream().filter(p -> p.phase().equals(phase) && p.kind().equals(kind)).findFirst().orElseThrow();
    }

    /** The order stats of the fault phase. */
    public PhaseStats faultOrders() {
        return phase("fault", "order");
    }

    /** How many events of this type a dependency had. */
    public long count(String dependency, String type) {
        return events.stream().filter(e -> e.dependency().equals(dependency) && e.type().equals(type)).count();
    }

    /** True when the dependency's circuit opened at some point. */
    public boolean circuitOpened(String dependency) {
        return events.stream().anyMatch(e -> e.dependency().equals(dependency) && "circuit".equals(e.type())
                && "OPEN".equals(e.detail()));
    }

    /** Orders that ended in this state. */
    public int orders(String status) {
        return ordersByStatus.getOrDefault(status, 0);
    }
}
