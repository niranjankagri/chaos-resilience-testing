package com.niranjankagri.checkout.chaos;

import com.niranjankagri.checkout.support.Api;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Sends the scenario's load and switches the fault on and off at the planned moments.
 *
 * <p>Every request is sent on its own virtual thread at its planned time, so the load stays the same when
 * the service slows down: a slow answer cannot hold back the next request, as it would with a fixed pool of
 * clients. Each order has a new Idempotency-Key and asks for one keyboard or one mouse.
 */
public final class LoadDriver {

    /** What the driver measured, plus when the fault really started and stopped. */
    public record Run(List<Sample> samples, long faultStartMillis, long faultEndMillis, long startEpochMillis) {
    }

    private final Api api;

    public LoadDriver(Api api) {
        this.api = api;
    }

    public Run run(Scenario scenario) throws Exception {
        List<Sample> samples = Collections.synchronizedList(new ArrayList<>());
        List<Thread> requests = Collections.synchronizedList(new ArrayList<>());
        long startEpoch = System.currentTimeMillis();
        long start = System.nanoTime();

        Thread reads = scenario.productReadsPerSecond() == 0 ? null : Thread.ofVirtual().start(() ->
                paced(start, scenario.productReadsPerSecond(), scenario.totalMillis(), i ->
                        requests.add(Thread.ofVirtual().start(() -> samples.add(read(start))))));

        long faultStart = -1;
        long faultEnd = -1;
        long interval = 1_000_000_000L / scenario.ordersPerSecond();
        long count = scenario.totalMillis() * scenario.ordersPerSecond() / 1000;
        for (long i = 0; i < count; i++) {
            long due = start + i * interval;
            LockSupport.parkNanos(due - System.nanoTime());
            long now = elapsed(start);
            if (faultStart < 0 && now >= scenario.faultStartMillis()) {
                faultStart = now;               // from the moment injection begins
                scenario.inject().run();
            }
            if (faultEnd < 0 && now >= scenario.faultEndMillis()) {
                scenario.heal().run();
                faultEnd = elapsed(start);      // once the fault is really gone
            }
            String sku = i % 2 == 0 ? "KB-01" : "MS-01";
            requests.add(Thread.ofVirtual().start(() -> samples.add(order(start, sku))));
        }
        if (reads != null) {
            reads.join();
        }
        for (Thread request : List.copyOf(requests)) {
            request.join();
        }
        List<Sample> sorted = new ArrayList<>(samples);
        sorted.sort((a, b) -> Long.compare(a.startMillis(), b.startMillis()));
        return new Run(sorted, faultStart, faultEnd, startEpoch);
    }

    private Sample order(long start, String sku) {
        long sent = elapsed(start);
        try {
            Api.Answer answer = api.placeOrder("load-" + UUID.randomUUID(), sku, 1);
            return new Sample("order", sent, answer.millis(), answer.status(), answer.orderStatus(), "");
        } catch (RuntimeException e) {
            return new Sample("order", sent, elapsed(start) - sent, 0, "", e.getClass().getSimpleName());
        }
    }

    private Sample read(long start) {
        long sent = elapsed(start);
        try {
            Api.Answer answer = api.products();
            return new Sample("products", sent, answer.millis(), answer.status(), "", "");
        } catch (RuntimeException e) {
            return new Sample("products", sent, elapsed(start) - sent, 0, "", e.getClass().getSimpleName());
        }
    }

    private static void paced(long start, int perSecond, long totalMillis, java.util.function.LongConsumer send) {
        long interval = 1_000_000_000L / perSecond;
        long count = totalMillis * perSecond / 1000;
        for (long i = 0; i < count; i++) {
            LockSupport.parkNanos(start + i * interval - System.nanoTime());
            send.accept(i);
        }
    }

    private static long elapsed(long start) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }
}
