package com.apirat.shop.support.observability;

import com.apirat.shop.logexport.OpenTelemetryLogAppender;
import com.apirat.shop.support.messaging.EventTraces;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.tracing.exporter.SpanExportingPredicate;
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

    /** Jobs look for work all the time. Only the runs that found some, or failed, are worth a trace: they log it. */
    @Bean
    public SpanExportingPredicate ignoreIdleJobs() {
        return span -> span.getName() == null
                || !span.getName().startsWith("task ")
                || span.getTags().containsKey(EventTraces.HAS_EVENTS)
                || span.getTags().containsKey(OpenTelemetryLogAppender.LOGGED)
                || span.getError() != null;
    }

    @Bean
    @ConditionalOnBooleanProperty("management.logging.export.otlp.enabled")
    public OpenTelemetryLogAppender openTelemetryLogAppender(OpenTelemetry openTelemetry) {
        return OpenTelemetryLogAppender.attachTo(openTelemetry);
    }
}
