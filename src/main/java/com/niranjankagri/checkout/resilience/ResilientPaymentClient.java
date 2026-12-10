package com.niranjankagri.checkout.resilience;

import com.niranjankagri.checkout.payment.Charge;
import com.niranjankagri.checkout.payment.PaymentClient;
import java.util.UUID;

/** The payment client with its policy around every call. */
public class ResilientPaymentClient implements PaymentClient {

    private final PaymentClient delegate;
    private final DependencyPolicy policy;

    public ResilientPaymentClient(PaymentClient delegate, DependencyPolicy policy) {
        this.delegate = delegate;
        this.policy = policy;
    }

    @Override
    public Charge charge(UUID orderId, long amountCents) {
        return policy.call(() -> delegate.charge(orderId, amountCents));
    }

    @Override
    public Charge status(UUID orderId) {
        return policy.call(() -> delegate.status(orderId));
    }

    @Override
    public Charge cancel(UUID orderId) {
        return policy.call(() -> delegate.cancel(orderId));
    }
}
