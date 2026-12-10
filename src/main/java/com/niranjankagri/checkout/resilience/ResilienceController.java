package com.niranjankagri.checkout.resilience;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /ops/resilience}: circuit states, free bulkhead places, and the recent events. */
@RestController
public class ResilienceController {

    private final List<DependencyPolicy> policies;
    private final ResilienceEvents events;

    public ResilienceController(List<DependencyPolicy> policies, ResilienceEvents events) {
        this.policies = policies;
        this.events = events;
    }

    @GetMapping("/ops/resilience")
    public Map<String, Object> state() {
        Map<String, Object> state = new LinkedHashMap<>();
        for (DependencyPolicy policy : policies) {
            state.put(policy.name(), Map.of(
                    "circuit", policy.circuitState(),
                    "availableConcurrentCalls", policy.availableConcurrentCalls(),
                    "retries", events.count(policy.name(), "retry"),
                    "refusedOpenCircuit", events.count(policy.name(), "refused-open-circuit"),
                    "refusedBulkheadFull", events.count(policy.name(), "refused-bulkhead-full")));
        }
        state.put("events", events.all());
        return state;
    }
}
