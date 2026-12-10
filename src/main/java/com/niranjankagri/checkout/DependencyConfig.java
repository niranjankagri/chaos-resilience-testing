package com.niranjankagri.checkout;

import com.niranjankagri.checkout.inventory.HttpInventoryClient;
import com.niranjankagri.checkout.inventory.InventoryClient;
import com.niranjankagri.checkout.payment.HttpPaymentClient;
import com.niranjankagri.checkout.payment.PaymentClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The clients of the two HTTP dependencies. */
@Configuration
public class DependencyConfig {

    @Bean
    InventoryClient inventoryClient(CheckoutSettings settings) {
        return new HttpInventoryClient(settings.inventory());
    }

    @Bean
    PaymentClient paymentClient(CheckoutSettings settings) {
        return new HttpPaymentClient(settings.payment());
    }
}
