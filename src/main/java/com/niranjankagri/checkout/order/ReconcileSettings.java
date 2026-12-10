package com.niranjankagri.checkout.order;

import java.time.Duration;

/**
 * When the reconciler runs.
 *
 * @param interval    pause between two rounds
 * @param settleAfter an unfinished order is only touched after this long without a change: longer than the
 *                    slowest possible request, so the reconciler never races a request that is still running
 */
public record ReconcileSettings(Duration interval, Duration settleAfter) {
}
