# Chaos and resilience testing

[![CI](https://github.com/niranjankagri/chaos-resilience-testing/actions/workflows/ci.yml/badge.svg)](https://github.com/niranjankagri/chaos-resilience-testing/actions/workflows/ci.yml)

A small checkout service, its dependencies broken on purpose under steady load, and a check afterwards that
no customer lost money, no order was lost and no stock was held for nothing.

Each scenario sends 20 orders a second for 17 seconds: 3 s of normal traffic, then a fault on one dependency
for 6 s, then 8 s to recover. The faults are the same on every run (fixed latencies, cut connections, every
third request failing), so a result can be compared with the last one. The scenarios run in CI on every push
and once a week.

![Chaos report: summary and the payment-timeout scenario](docs/images/report-overview.png)

## What is broken, and what must still hold

| Scenario | Fault | What the service must do |
|---|---|---|
| Payment slow, within the timeout | +300 ms on every payment answer (timeout 800 ms) | confirm every order; circuit stays closed |
| Payment slower than the timeout | +1,500 ms | open the circuit, refuse fast (503 p95 under 200 ms), reconcile charges whose answer was lost |
| Payment unreachable | connection cut | open the circuit, no charge without a confirmed order, healthy within 5 s |
| Payment answers lost | provider charges, the answer never arrives | retry with the same key, never charge twice |
| Bulkhead | +500 ms at 30 orders/s, catalog reads alongside | refuse calls over the limit at once; catalog stays fast |
| Inventory flaky | every third reservation answers 503 | one retry saves most orders; the rest get a clean 503; circuit stays closed |
| Database unreachable | PostgreSQL connection cut | 503 within 1 s, never 500; healthy within 6 s |

After every scenario, six invariants are checked across the database, the payment provider and the inventory
service:

1. every confirmed order was charged once, for its amount, with the payment id stored;
2. no customer was charged for an order that is not confirmed;
3. stock is held for confirmed orders only, in their quantity;
4. every order ended in a final state, with nothing left to release;
5. every order request was answered within 3 s;
6. no 500s and no request left without an answer.

## How a failed order stays correct

The hard case is a payment call that fails *after* the provider may have charged: a timeout, a lost answer.
The service does not guess. Each failure says whether the dependency could have done the work:

- connection refused, connect timeout, 503: it did not; the order is `FAILED` and the stock is released;
- read timeout, connection reset, other 5xx: it may have; the order is `PAYMENT_PENDING` and the customer
  gets `202`.

A reconciler then asks the provider about every pending order, using the order id as the idempotency key. If
the charge exists, the order is confirmed. If it does not, the reconciler *cancels* the key before failing
the order, so a charge that arrives late is refused by the provider instead of taking money for a failed
order.

![Chaos report: the payment answers lost scenario](docs/images/report-answers-lost.png)

## What the measurements changed

The first runs did not pass, and the fixes are in the history:

- **Payment bulkhead 8 → 10.** By Little's law, 20 orders/s × 300 ms is about 7 calls in flight; with 8 slots
  one run refused an order in the "slow but fine" scenario.
- **Inventory: one retry does not hide one failure in three.** Under concurrent load another order can take
  the "good" request between an attempt and its retry, so on a busy machine about 1 order in 9 failed twice
  (115 of 122 confirmed; 120 of 120 on the CI runner). The hypothesis now asks for 80 % and checks that the
  others get a clean 503.
- **Database recovery target 6 s, not 5.** While the database is down, HikariCP 7.1 retries new connections
  with a back-off that doubles up to a hard-coded 5 s. The pool's debug log showed the next attempt 4 s after
  the database was back.
- **Phases by overlap, not by start time.** A request already in flight when the fault starts can be hit by
  it, so it counts in the fault phase.

## Design

- **Decorators per dependency:** retry → circuit breaker → bulkhead → HTTP call (Resilience4j core modules,
  wired by hand). The interface stays `InventoryClient` / `PaymentClient`; the resilient version wraps the HTTP
  one.
- **Idempotency both ways:** clients send an `Idempotency-Key`; the service uses the order id as the key for
  inventory and payment.
- **Fault injection:** Toxiproxy sits between the service and PostgreSQL, the inventory fake and the payment
  fake. The fakes run in the test JVM and record every request, so the invariants check what really happened
  at each dependency.
- **Open-model load:** requests are sent on a fixed schedule on virtual threads; a slow answer does not delay
  the next request, as with real customers.
- **Report:** `target/chaos-report/index.html` (one section per scenario, no JavaScript) and `summary.md` for
  the CI job summary; raw results in `target/chaos-results/*.json`.

## How to run

Needs JDK 25 and Docker.

```bash
./mvnw verify                         # everything, about 4 minutes
./mvnw verify -DexcludedGroups=chaos  # service and resilience tests only
./mvnw verify -Dgroups=chaos          # chaos scenarios only
# report: target/chaos-report/index.html
```

## Project structure

```text
src/main/java/.../checkout/
  catalog/      products
  order/        orders, OrderService, Reconciler
  inventory/    inventory client (HTTP)
  payment/      payment client (HTTP)
  resilience/   DependencyPolicy (retry, circuit breaker, bulkhead), resilient clients
  dependency/   timeouts, failure classification
src/test/java/.../checkout/
  fakes/        inventory and payment fakes
  support/      Testcontainers + Toxiproxy environment, API client
  flow/         order flow and reconciler tests
  resilience/   policy tests
  chaos/        load driver, scenarios, invariants, report
```

## License

MIT
