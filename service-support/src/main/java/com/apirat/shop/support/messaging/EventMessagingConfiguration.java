package com.apirat.shop.support.messaging;

import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class EventMessagingConfiguration {

    @Bean
    public EventTraces eventTraces(Tracer tracer, Propagator propagator) {
        return new EventTraces(tracer, propagator);
    }

    @Bean
    public EventOutbox eventOutbox(
            JdbcClient jdbcClient, JsonMapper jsonMapper, EventTraces traces, OutboxPublisher publisher) {
        return new JdbcEventOutbox(jdbcClient, jsonMapper, traces, publisher);
    }

    @Bean
    public OutboxPublisher outboxPublisher(
            JdbcClient jdbcClient,
            KafkaTemplate<String, String> kafkaTemplate,
            PlatformTransactionManager transactionManager,
            Clock clock,
            EventTraces traces) {
        return new OutboxPublisher(jdbcClient, kafkaTemplate, transactionManager, clock, traces);
    }

    @Bean
    public ProcessedEvents processedEvents(JdbcClient jdbcClient) {
        return new JdbcProcessedEvents(jdbcClient);
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        return DeadLetters.errorHandler(kafkaTemplate);
    }

    /** Retries until the database is back: a dead letter must not become a dead letter again. */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> deadLetterListenerContainerFactory(
            ConsumerFactory<String, String> consumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setCommonErrorHandler(
                new DefaultErrorHandler(new FixedBackOff(5_000, FixedBackOff.UNLIMITED_ATTEMPTS)));
        return factory;
    }

    /** {@code replay-within} must stay well below {@code app.event-history.keep-processed}. */
    @Bean
    public DeadLetterInbox deadLetterInbox(
            JdbcClient jdbcClient,
            KafkaTemplate<String, String> kafkaTemplate,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${spring.kafka.consumer.group-id}") String consumerGroup,
            @Value("${app.dead-letters.replay-within:14d}") Duration replayWithin) {
        return new DeadLetterInbox(
                jdbcClient,
                kafkaTemplate,
                new TransactionTemplate(transactionManager),
                clock,
                consumerGroup,
                replayWithin);
    }

    /** Spring Boot hands it to every listener. */
    @Bean
    public EventDelays eventDelays(MeterRegistry registry, Clock clock) {
        return new EventDelays(registry, clock);
    }

    @Bean
    public EventMetrics eventMetrics(JdbcClient jdbcClient) {
        return new EventMetrics(jdbcClient);
    }
}
