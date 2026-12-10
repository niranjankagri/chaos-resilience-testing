package com.niranjankagri.checkout.resilience;

import java.time.Duration;

/**
 * The resilience policy of one dependency.
 *
 * @param maxAttempts        attempts per call, the first included (retries are safe: every call carries an
 *                           idempotency key)
 * @param retryWait          wait between attempts
 * @param windowSize         the circuit breaker judges the last this many calls
 * @param minimumCalls       and only once it has seen at least this many
 * @param failureRatePercent it opens when this share of them failed
 * @param openFor            how long it stays open before letting test calls through
 * @param halfOpenCalls      test calls in half-open state; all must succeed to close it again
 * @param maxConcurrentCalls the bulkhead: calls in flight at once; one more is refused at once
 */
public record PolicySettings(int maxAttempts, Duration retryWait, int windowSize, int minimumCalls,
                             float failureRatePercent, Duration openFor, int halfOpenCalls, int maxConcurrentCalls) {
}
