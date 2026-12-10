package com.niranjankagri.checkout.payment;

import com.niranjankagri.checkout.dependency.DependencySettings;
import com.niranjankagri.checkout.dependency.HttpCalls;
import com.niranjankagri.checkout.dependency.HttpClients;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/** The payment provider over HTTP: {@code POST /payments}, {@code GET /payments/{key}}, {@code POST /payments/{key}/cancel}. */
public class HttpPaymentClient implements PaymentClient {

    static final String NAME = "payment";

    private final RestClient http;

    public HttpPaymentClient(DependencySettings settings) {
        this.http = HttpClients.restClient(settings);
    }

    @Override
    public Charge charge(UUID orderId, long amountCents) {
        return call(http.post()
                .uri("/payments")
                .header("Idempotency-Key", orderId.toString())
                .body(Map.of("orderId", orderId.toString(), "amountCents", amountCents)));
    }

    @Override
    public Charge status(UUID orderId) {
        return call(http.get().uri("/payments/{key}", orderId));
    }

    @Override
    public Charge cancel(UUID orderId) {
        return call(http.post().uri("/payments/{key}/cancel", orderId));
    }

    private Charge call(RestClient.RequestHeadersSpec<?> request) {
        try {
            return request.exchange((req, response) -> {
                int status = response.getStatusCode().value();
                if (status == 404) {
                    return new Charge(Charge.Status.NOT_FOUND, null);
                }
                if (status >= 500) {
                    throw HttpCalls.serverError(NAME, status);
                }
                // 200, 201, 402 (declined) and 409 (cancelled) all carry the charge as JSON
                ChargeBody body = response.bodyTo(ChargeBody.class);
                if (body == null || body.status() == null) {
                    throw HttpCalls.serverError(NAME, status);
                }
                return new Charge(Charge.Status.valueOf(body.status()), body.paymentId());
            });
        } catch (ResourceAccessException e) {
            throw HttpCalls.failure(NAME, e);
        }
    }

    /** The provider's JSON. */
    record ChargeBody(String paymentId, String status) {
    }
}
