package com.apirat.shop.order.infrastructure.config;

import com.apirat.shop.order.application.port.CheckoutMetrics;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.Order;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** Until PENDING_PAYMENT the customer waits for the system; what follows also contains the time they need to pay. */
@Component
public class MicrometerCheckoutMetrics implements CheckoutMetrics {

    private final MeterRegistry registry;

    public MicrometerCheckoutMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void changed(Checkout checkout, Instant now) {
        String reason = checkout.orders().stream()
                .map(Order::cancelReason)
                .filter(Objects::nonNull)
                .map(Enum::name)
                .findFirst()
                .orElse("NONE");
        Timer.builder("apirat.checkout")
                .description("Time from placing a checkout until it reached a status")
                .tag("status", checkout.status().name())
                .tag("reason", reason)
                .register(registry)
                .record(Duration.between(checkout.createdAt(), now));
    }
}
