package com.apirat.shop.gateway.config;

import com.apirat.shop.logexport.OpenTelemetryLogAppender;
import io.micrometer.observation.ObservationPredicate;
import io.opentelemetry.api.OpenTelemetry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.reactive.observation.ServerRequestObservationContext;

@Configuration
public class GatewayObservabilityConfiguration {

    /** Health checks call all the time; nobody looks for their traces. */
    @Bean
    public ObservationPredicate ignoreActuator() {
        return (name, context) -> !(context instanceof ServerRequestObservationContext request
                && request.getCarrier().getURI().getPath().startsWith("/actuator"));
    }

    @Bean
    @ConditionalOnBooleanProperty("management.logging.export.otlp.enabled")
    public OpenTelemetryLogAppender openTelemetryLogAppender(OpenTelemetry openTelemetry) {
        return OpenTelemetryLogAppender.attachTo(openTelemetry);
    }
}
