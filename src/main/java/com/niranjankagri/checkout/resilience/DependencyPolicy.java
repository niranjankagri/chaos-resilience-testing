package com.niranjankagri.checkout.resilience;

import com.niranjankagri.checkout.dependency.DependencyUnavailableException;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Retry, circuit breaker and bulkhead for one dependency, in that order from the outside in:
 *
 * <pre>retry( circuit breaker( bulkhead( HTTP call ) ) )</pre>
 *
 * <ul>
 *   <li>the <b>bulkhead</b> limits calls in flight, so a slow dependency cannot tie up every request;
 *       a call over the limit is refused at once instead of waiting;
 *   <li>the <b>circuit breaker</b> counts every attempt; when too many fail it opens and refuses calls at
 *       once for a while, which gives the dependency room to recover and the customer a fast answer;
 *   <li>the <b>retry</b> repeats a failed attempt, but not one the circuit breaker or the bulkhead refused:
 *       those are deliberate "no", and retrying them would only add load.
 * </ul>
 *
 * Only {@link DependencyUnavailableException} counts as a failure. A business answer (out of stock,
 * declined) is a successful call. The timeout itself is the HTTP client's (see HttpClients): it ends the
 * call, so nothing keeps running after the caller has given up.
 */
public class DependencyPolicy {

    private final String name;
    private final CircuitBreaker circuitBreaker;
    private final Retry retry;
    private final Bulkhead bulkhead;

    public DependencyPolicy(String name, PolicySettings settings, ResilienceEvents events) {
        this.name = name;
        this.circuitBreaker = CircuitBreaker.of(name, CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(settings.windowSize())
                .minimumNumberOfCalls(settings.minimumCalls())
                .failureRateThreshold(settings.failureRatePercent())
                .waitDurationInOpenState(settings.openFor())
                .permittedNumberOfCallsInHalfOpenState(settings.halfOpenCalls())
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .recordExceptions(DependencyUnavailableException.class)
                .build());
        this.retry = Retry.of(name, RetryConfig.custom()
                .maxAttempts(settings.maxAttempts())
                .waitDuration(settings.retryWait())
                .retryExceptions(DependencyUnavailableException.class)
                .build());
        this.bulkhead = Bulkhead.of(name, BulkheadConfig.custom()
                .maxConcurrentCalls(settings.maxConcurrentCalls())
                .maxWaitDuration(Duration.ZERO)
                .build());

        circuitBreaker.getEventPublisher().onStateTransition(e ->
                events.add(name, "circuit", e.getStateTransition().getToState().name()));
        circuitBreaker.getEventPublisher().onCallNotPermitted(e -> events.add(name, "refused-open-circuit", ""));
        retry.getEventPublisher().onRetry(e -> events.add(name, "retry", "attempt " + (e.getNumberOfRetryAttempts() + 1)));
        bulkhead.getEventPublisher().onCallRejected(e -> events.add(name, "refused-bulkhead-full", ""));
    }

    /**
     * Runs the call under the policy.
     *
     * @throws DependencyUnavailableException when it gave no answer. {@code maybeProcessed} is true if
     *         <em>any</em> attempt may have reached the dependency: one lost answer is enough to make the
     *         outcome unknown, even if the last attempt was refused before it was sent.
     */
    public <T> T call(Supplier<T> call) {
        AtomicBoolean maybeProcessed = new AtomicBoolean();
        Supplier<T> attempt = () -> {
            try {
                return call.get();
            } catch (DependencyUnavailableException e) {
                if (e.maybeProcessed()) {
                    maybeProcessed.set(true);
                }
                throw e;
            }
        };
        Supplier<T> decorated = Retry.decorateSupplier(retry,
                CircuitBreaker.decorateSupplier(circuitBreaker, Bulkhead.decorateSupplier(bulkhead, attempt)));
        try {
            return decorated.get();
        } catch (CallNotPermittedException e) {
            throw new DependencyUnavailableException(name, maybeProcessed.get(), "circuit open", e);
        } catch (BulkheadFullException e) {
            throw new DependencyUnavailableException(name, maybeProcessed.get(), "bulkhead full", e);
        } catch (DependencyUnavailableException e) {
            throw new DependencyUnavailableException(name, maybeProcessed.get(), e.getMessage(), e);
        }
    }

    /** The dependency's name. */
    public String name() {
        return name;
    }

    /** CLOSED, OPEN, HALF_OPEN. */
    public String circuitState() {
        return circuitBreaker.getState().name();
    }

    /** Calls the bulkhead would still let in right now. */
    public int availableConcurrentCalls() {
        return bulkhead.getMetrics().getAvailableConcurrentCalls();
    }

    /** Closes the circuit and forgets its history (between test scenarios). */
    public void reset() {
        circuitBreaker.reset();
    }
}
