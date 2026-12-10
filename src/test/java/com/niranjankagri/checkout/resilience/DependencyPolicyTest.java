package com.niranjankagri.checkout.resilience;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.niranjankagri.checkout.dependency.DependencyUnavailableException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** The policy on its own: plain suppliers instead of HTTP calls, no network, no containers. */
class DependencyPolicyTest {

    private final ResilienceEvents events = new ResilienceEvents();
    private final DependencyPolicy policy = new DependencyPolicy("payment",
            new PolicySettings(2, Duration.ofMillis(10), 4, 4, 50, Duration.ofMillis(300), 2, 2), events);

    private static DependencyUnavailableException lostAnswer() {
        return new DependencyUnavailableException("payment", true, "timeout", null);
    }

    private static DependencyUnavailableException refused() {
        return new DependencyUnavailableException("payment", false, "connection refused", null);
    }

    @Test
    void aFailedAttemptIsRetriedOnce() {
        AtomicInteger calls = new AtomicInteger();

        String result = policy.call(() -> {
            if (calls.incrementAndGet() == 1) {
                throw refused();
            }
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(calls).hasValue(2);
        assertThat(events.count("payment", "retry")).isEqualTo(1);
    }

    @Test
    void oneLostAnswerMakesTheOutcomeUnknownEvenIfTheLastAttemptWasRefused() {
        AtomicInteger calls = new AtomicInteger();
        Supplier<String> call = () -> {
            throw calls.incrementAndGet() == 1 ? lostAnswer() : refused();
        };

        DependencyUnavailableException e = catchThrowableOfType(DependencyUnavailableException.class,
                () -> policy.call(call));

        assertThat(calls).hasValue(2);
        assertThat(e.maybeProcessed()).isTrue();
    }

    @Test
    void refusedAttemptsOnlyMeanNothingHappened() {
        DependencyUnavailableException e = catchThrowableOfType(DependencyUnavailableException.class,
                () -> policy.call(() -> {
                    throw refused();
                }));

        assertThat(e.maybeProcessed()).isFalse();
    }

    @Test
    void theCircuitOpensRefusesAtOnceAndClosesAfterSuccessfulTestCalls() throws Exception {
        // 2 calls x 2 attempts = 4 failures in a window of 4: open
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> policy.call(() -> {
                throw refused();
            })).isInstanceOf(DependencyUnavailableException.class);
        }
        assertThat(policy.circuitState()).isEqualTo("OPEN");

        AtomicInteger reached = new AtomicInteger();
        DependencyUnavailableException e = catchThrowableOfType(DependencyUnavailableException.class,
                () -> policy.call(reached::incrementAndGet));
        assertThat(e.getMessage()).contains("circuit open");
        assertThat(e.maybeProcessed()).isFalse();
        assertThat(reached).hasValue(0);

        Thread.sleep(400);
        assertThat(policy.circuitState()).isEqualTo("HALF_OPEN");
        policy.call(() -> "ok");
        policy.call(() -> "ok");
        assertThat(policy.circuitState()).isEqualTo("CLOSED");
        assertThat(events.all()).extracting(ResilienceEvents.Event::detail)
                .containsSubsequence("OPEN", "HALF_OPEN", "CLOSED");
    }

    @Test
    void theBulkheadRefusesTheCallOverTheLimitAtOnce() throws Exception {
        CountDownLatch inside = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        Runnable slowCall = () -> policy.call(() -> {
            inside.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "slow";
        });
        Thread first = Thread.ofVirtual().start(slowCall);
        Thread second = Thread.ofVirtual().start(slowCall);
        inside.await();

        long start = System.nanoTime();
        DependencyUnavailableException e = catchThrowableOfType(DependencyUnavailableException.class,
                () -> policy.call(() -> "third"));
        long millis = (System.nanoTime() - start) / 1_000_000;

        release.countDown();
        first.join();
        second.join();
        assertThat(e.getMessage()).contains("bulkhead full");
        assertThat(millis).isLessThan(50);
        assertThat(events.count("payment", "refused-bulkhead-full")).isEqualTo(1);
    }

    @Test
    void aBusinessAnswerIsNotAFailure() {
        for (int i = 0; i < 10; i++) {
            assertThat(policy.call(() -> "DECLINED")).isEqualTo("DECLINED");
        }
        assertThat(policy.circuitState()).isEqualTo("CLOSED");
    }
}
