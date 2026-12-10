package com.niranjankagri.checkout.inventory;

import com.niranjankagri.checkout.dependency.DependencySettings;
import com.niranjankagri.checkout.dependency.HttpCalls;
import com.niranjankagri.checkout.dependency.HttpClients;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/** The inventory service over HTTP: {@code POST /reservations} and {@code DELETE /reservations/{key}}. */
public class HttpInventoryClient implements InventoryClient {

    static final String NAME = "inventory";

    private final RestClient http;

    public HttpInventoryClient(DependencySettings settings) {
        this.http = HttpClients.restClient(settings);
    }

    @Override
    public Reservation reserve(UUID orderId, String sku, int quantity) {
        try {
            return http.post()
                    .uri("/reservations")
                    .header("Idempotency-Key", orderId.toString())
                    .body(Map.of("sku", sku, "quantity", quantity))
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200 || status == 201) {
                            return Reservation.RESERVED;
                        }
                        if (status == 409) {
                            return Reservation.OUT_OF_STOCK;
                        }
                        throw HttpCalls.serverError(NAME, status);
                    });
        } catch (ResourceAccessException e) {
            throw HttpCalls.failure(NAME, e);
        }
    }

    @Override
    public void release(UUID orderId) {
        try {
            http.delete()
                    .uri("/reservations/{key}", orderId)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status != 204 && status != 200) {
                            throw HttpCalls.serverError(NAME, status);
                        }
                        return null;
                    });
        } catch (ResourceAccessException e) {
            throw HttpCalls.failure(NAME, e);
        }
    }
}
