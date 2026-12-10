package com.niranjankagri.checkout.chaos;

import java.util.List;

/**
 * The answers of one phase for one kind of request.
 *
 * @param phase      baseline, fault or recovery
 * @param kind       order or products
 * @param requests   requests sent in the phase
 * @param confirmed  201
 * @param accepted   202: outcome later
 * @param rejected   409
 * @param failed     503
 * @param other      anything else, including no answer
 * @param p50Millis  median latency
 * @param p95Millis  95th percentile latency
 * @param maxMillis  slowest answer
 * @param failedP95Millis 95th percentile of the 503 answers alone: how fast the service says "not now"
 */
public record PhaseStats(String phase, String kind, int requests, int confirmed, int accepted, int rejected, int failed,
                         int other, long p50Millis, long p95Millis, long maxMillis, long failedP95Millis) {

    static PhaseStats of(String phase, String kind, List<Sample> samples) {
        List<Long> all = samples.stream().map(Sample::millis).sorted().toList();
        List<Long> failures = samples.stream().filter(s -> s.status() == 503).map(Sample::millis).sorted().toList();
        int confirmed = count(samples, 201);
        int accepted = count(samples, 202);
        int rejected = count(samples, 409);
        int failed = count(samples, 503);
        int ok200 = "products".equals(kind) ? count(samples, 200) : 0;
        return new PhaseStats(phase, kind, samples.size(), confirmed + ok200, accepted, rejected, failed,
                samples.size() - confirmed - accepted - rejected - failed - ok200,
                percentile(all, 50), percentile(all, 95), all.isEmpty() ? 0 : all.getLast(), percentile(failures, 95));
    }

    private static int count(List<Sample> samples, int status) {
        return (int) samples.stream().filter(s -> s.status() == status).count();
    }

    /** Nearest-rank percentile; 0 for no samples. */
    static long percentile(List<Long> sorted, int percent) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int rank = (int) Math.ceil(percent / 100.0 * sorted.size());
        return sorted.get(Math.max(0, rank - 1));
    }

    /** Share of requests answered with success (201, or 200 for reads), 0 to 1. */
    public double successRate() {
        return requests == 0 ? 1 : confirmed / (double) requests;
    }

}
