package com.apirat.shop.support.observability;

import io.micrometer.observation.ObservationPredicate;
import io.opentelemetry.api.OpenTelemetry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/** The settings are in {@code observability.yml}. */
@Configuration
public class ObservabilityConfiguration {

    /** Health checks and Prometheus call all the time; nobody looks for their traces. */
    @Bean
    public ObservationPredicate ignoreActuator() {
        return (name, context) -> !(context instanceof ServerRequestObservationContext request
                && request.getCarrier().getRequestURI().startsWith("/actuator"));
    }

    @Bean
    @ConditionalOnBooleanProperty("management.logging.export.otlp.enabled")
    public OpenTelemetryLogAppender openTelemetryLogAppender(OpenTelemetry openTelemetry) {
        OpenTelemetryLogAppender appender = new OpenTelemetryLogAppender(openTelemetry.getLogsBridge());
        appender.attach();
        return appender;
    }
}
