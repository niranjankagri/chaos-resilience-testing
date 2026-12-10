package com.niranjankagri.checkout.flow;

import static org.assertj.core.api.Assertions.assertThat;

import com.niranjankagri.checkout.support.Api.Answer;
import com.niranjankagri.checkout.support.CheckoutTest;
import com.niranjankagri.checkout.support.Environment;
import org.junit.jupiter.api.Test;

/** The order flow with every dependency healthy: the business answers before any fault is injected. */
class OrderFlowTest extends CheckoutTest {

    @Test
    void anOrderReservesStockChargesOnceAndIsConfirmed() {
        Answer answer = api.placeOrder("req-1", "KB-01", 2);

        assertThat(answer.status()).isEqualTo(201);
        assertThat(answer.orderStatus()).isEqualTo("CONFIRMED");
        String key = answer.orderId().toString();
        assertThat(Environment.INVENTORY.reservations().get(key).quantity()).isEqualTo(2);
        assertThat(Environment.PAYMENT.charges().get(key).amountCents()).isEqualTo(9998);
        assertThat(answer.body().get("paymentId").asString()).isEqualTo(Environment.PAYMENT.charges().get(key).paymentId());
    }

    @Test
    void theSameRequestTwiceIsOneOrder() {
        Answer first = api.placeOrder("req-2", "MS-01", 1);
        Answer second = api.placeOrder("req-2", "MS-01", 1);

        assertThat(second.status()).isEqualTo(201);
        assertThat(second.orderId()).isEqualTo(first.orderId());
        assertThat(Environment.PAYMENT.charges()).hasSize(1);
        assertThat(Environment.PAYMENT.attempts().get(first.orderId().toString())).isEqualTo(1);
    }

    @Test
    void outOfStockIsRejectedAndNothingIsCharged() {
        Answer answer = api.placeOrder("req-3", "MN-27", 3);

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.body().get("reason").asString()).isEqualTo("out of stock");
        assertThat(Environment.PAYMENT.charges()).isEmpty();
        assertThat(Environment.INVENTORY.reservations()).isEmpty();
    }

    @Test
    void aDeclinedPaymentIsRejectedAndTheStockGoesBack() {
        Environment.PAYMENT.declineAbove(10_000);

        Answer answer = api.placeOrder("req-4", "MN-27", 1);

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.body().get("reason").asString()).isEqualTo("payment declined");
        assertThat(Environment.INVENTORY.reservations()).isEmpty();
        assertThat(answer.body().get("releasePending").asBoolean()).isTrue();
        assertThat(jdbc.sql("SELECT release_pending FROM orders").query(Boolean.class).single()).isFalse();
    }

    @Test
    void badRequestsAreRefusedBeforeAnyDependencyIsCalled() {
        assertThat(api.placeOrder("req-5", "XX-99", 1).status()).isEqualTo(404);
        assertThat(api.placeOrder("req-6", "KB-01", 0).status()).isEqualTo(400);
        assertThat(Environment.INVENTORY.requests()).isZero();
    }

    @Test
    void theCatalogComesFromTheDatabase() {
        Answer answer = api.products();

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.body()).hasSize(3);
    }
}
