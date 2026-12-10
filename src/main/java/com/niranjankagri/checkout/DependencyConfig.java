package com.niranjankagri.checkout;

import com.niranjankagri.checkout.inventory.HttpInventoryClient;
import com.niranjankagri.checkout.inventory.InventoryClient;
import com.niranjankagri.checkout.payment.HttpPaymentClient;
import com.niranjankagri.checkout.payment.PaymentClient;
import com.niranjankagri.checkout.resilience.DependencyPolicy;
import com.niranjankagri.checkout.resilience.ResilienceEvents;
import com.niranjankagri.checkout.resilience.ResilientInventoryClient;
import com.niranjankagri.checkout.resilience.ResilientPaymentClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The clients of the two HTTP dependencies, each behind its own resilience policy. */
@Configuration
public class DependencyConfig {

    @Bean
    ResilienceEvents resilienceEvents() {
        return new ResilienceEvents();
    }

    @Bean
    DependencyPolicy inventoryPolicy(CheckoutSettings settings, ResilienceEvents events) {
        return new DependencyPolicy("inventory", settings.inventory().policy(), events);
    }

    @Bean
    DependencyPolicy paymentPolicy(CheckoutSettings settings, ResilienceEvents events) {
        return new DependencyPolicy("payment", settings.payment().policy(), events);
    }

    @Bean
    InventoryClient inventoryClient(CheckoutSettings settings, DependencyPolicy inventoryPolicy) {
        return new ResilientInventoryClient(new HttpInventoryClient(settings.inventory()), inventoryPolicy);
    }

    @Bean
    PaymentClient paymentClient(CheckoutSettings settings, DependencyPolicy paymentPolicy) {
        return new ResilientPaymentClient(new HttpPaymentClient(settings.payment()), paymentPolicy);
    }
}
