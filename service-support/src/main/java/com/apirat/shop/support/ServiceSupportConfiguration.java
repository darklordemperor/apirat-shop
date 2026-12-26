package com.apirat.shop.support;

import com.apirat.shop.support.messaging.EventHistoryCleanup;
import com.apirat.shop.support.messaging.EventMessagingConfiguration;
import com.apirat.shop.support.observability.ObservabilityConfiguration;
import com.apirat.shop.support.persistence.DatabaseConfiguration;
import com.apirat.shop.support.persistence.SpringTransactionRunner;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.support.security.LoginKeys;
import com.apirat.shop.support.web.DeadLetterController;
import com.apirat.shop.support.web.RequestIdFilter;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.JwkSetUriJwtDecoderBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Imported by every domain service. It needs a {@link Clock} bean and the tables {@code outbox_events},
 * {@code processed_events} and {@code dead_letters}, which each service creates in its own database.
 */
@Configuration
@EnableScheduling
@Import({
    EventMessagingConfiguration.class,
    DatabaseConfiguration.class,
    DeadLetterController.class,
    ObservabilityConfiguration.class
})
public class ServiceSupportConfiguration {

    @Bean
    public TransactionRunner transactionRunner(PlatformTransactionManager transactionManager) {
        return new SpringTransactionRunner(transactionManager);
    }

    @Bean
    public RequestIdFilter requestIdFilter() {
        return new RequestIdFilter();
    }

    @Bean
    public JwkSetUriJwtDecoderBuilderCustomizer rememberLoginKeys(
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String address) {
        return decoder -> LoginKeys.rememberDuringOutage(decoder, address, Duration.ofMinutes(5), Duration.ofHours(1));
    }

    /**
     * Ids of consumed events are kept much longer than the seven days of Kafka, because forgetting one too
     * early would apply its event twice.
     */
    @Bean
    public EventHistoryCleanup eventHistoryCleanup(
            JdbcClient jdbcClient,
            Clock clock,
            @Value("${app.event-history.keep-published:7d}") Duration keepPublished,
            @Value("${app.event-history.keep-processed:30d}") Duration keepProcessed) {
        return new EventHistoryCleanup(jdbcClient, clock, keepPublished, keepProcessed);
    }
}
