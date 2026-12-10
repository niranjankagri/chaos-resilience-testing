package com.niranjankagri.checkout.resilience;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * What the policies did, with timestamps: circuit breaker state changes, retries, calls refused by an open
 * circuit or a full bulkhead. Shown at {@code GET /ops/resilience}; the chaos tests use the timestamps to
 * measure how long a circuit stayed open.
 */
public class ResilienceEvents {

    /** One event. */
    public record Event(Instant at, String dependency, String type, String detail) {
    }

    private final List<Event> events = new ArrayList<>();

    /** Records an event now. */
    public synchronized void add(String dependency, String type, String detail) {
        events.add(new Event(Instant.now(), dependency, type, detail));
    }

    /** All events since the last {@link #clear()}, oldest first. */
    public synchronized List<Event> all() {
        return List.copyOf(events);
    }

    /** How many events of this type a dependency had. */
    public synchronized long count(String dependency, String type) {
        return events.stream().filter(e -> e.dependency().equals(dependency) && e.type().equals(type)).count();
    }

    /** Forgets everything (between test scenarios). */
    public synchronized void clear() {
        events.clear();
    }
}
