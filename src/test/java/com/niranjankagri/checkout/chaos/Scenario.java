package com.niranjankagri.checkout.chaos;

import java.time.Duration;

/**
 * The plan of one chaos scenario: a steady load, and a fault that starts after the baseline and stops
 * before the recovery phase.
 *
 * <pre>
 * |-- baseline --|------ fault ------|------- recovery -------|
 * 0              3 s                 9 s                      17 s
 * </pre>
 *
 * @param id                    file name of the result
 * @param title                 one line for the report
 * @param fault                 what is broken, in words
 * @param ordersPerSecond       order requests per second, sent on time whatever the answers do (an open
 *                              workload: a slow service does not slow the clients down)
 * @param productReadsPerSecond catalog reads per second alongside, 0 for none
 * @param baseline              healthy start
 * @param faultFor              how long the fault lasts
 * @param recovery              healthy end
 * @param inject                switches the fault on
 * @param heal                  switches it off
 */
public record Scenario(String id, String title, String fault, int ordersPerSecond, int productReadsPerSecond,
                       Duration baseline, Duration faultFor, Duration recovery, Action inject, Action heal) {

    /** A step that may throw (Toxiproxy calls throw IOException). */
    @FunctionalInterface
    public interface Action {
        void run() throws Exception;
    }

    /** The default timing: 3 s baseline, 6 s fault, 8 s recovery, 20 orders per second. */
    public static Scenario of(String id, String title, String fault, Action inject, Action heal) {
        return new Scenario(id, title, fault, 20, 0, Duration.ofSeconds(3), Duration.ofSeconds(6),
                Duration.ofSeconds(8), inject, heal);
    }

    /** The same scenario with catalog reads alongside the orders. */
    public Scenario withProductReads(int perSecond) {
        return new Scenario(id, title, fault, ordersPerSecond, perSecond, baseline, faultFor, recovery, inject, heal);
    }

    /** The same scenario with another order rate. */
    public Scenario withOrdersPerSecond(int perSecond) {
        return new Scenario(id, title, fault, perSecond, productReadsPerSecond, baseline, faultFor, recovery, inject, heal);
    }

    public long faultStartMillis() {
        return baseline.toMillis();
    }

    public long faultEndMillis() {
        return baseline.plus(faultFor).toMillis();
    }

    public long totalMillis() {
        return baseline.plus(faultFor).plus(recovery).toMillis();
    }
}
