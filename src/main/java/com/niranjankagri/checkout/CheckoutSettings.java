package com.niranjankagri.checkout;

import com.niranjankagri.checkout.dependency.DependencySettings;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The {@code checkout.*} settings in application.yml.
 *
 * @param inventory the inventory service
 * @param payment   the payment provider
 */
@ConfigurationProperties("checkout")
public record CheckoutSettings(DependencySettings inventory, DependencySettings payment) {
}
