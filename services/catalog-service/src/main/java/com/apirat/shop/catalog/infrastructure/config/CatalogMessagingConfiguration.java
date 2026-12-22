package com.apirat.shop.catalog.infrastructure.config;

import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.ExponentialBackOff;
import tools.jackson.core.JacksonException;

@Configuration
@EnableScheduling
public class CatalogMessagingConfiguration {

    public static final String DEAD_LETTER_SUFFIX = "-dlt";
    private static final int PARTITIONS = 3;

    /** Consumed topics are declared too, so this service can start before user-service. */
    @Bean
    public KafkaAdmin.NewTopics catalogTopics() {
        return new KafkaAdmin.NewTopics(
                topic(VariantCreatedEvent.TOPIC),
                topic(SellerApprovedEvent.TOPIC),
                topic(SellerApprovedEvent.TOPIC + DEAD_LETTER_SUFFIX),
                topic(UserBlockedEvent.TOPIC),
                topic(UserBlockedEvent.TOPIC + DEAD_LETTER_SUFFIX));
    }

    /**
     * Transient failures are retried for about a minute; malformed or inconsistent events go straight
     * to the dead-letter topic so they never block the partition.
     */
    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, exception) -> new TopicPartition(record.topic() + DEAD_LETTER_SUFFIX, -1));
        ExponentialBackOff backOff = new ExponentialBackOff(500, 2);
        backOff.setMaxInterval(10_000);
        backOff.setMaxElapsedTime(60_000);
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);
        errorHandler.addNotRetryableExceptions(
                JacksonException.class, IllegalArgumentException.class, DataIntegrityViolationException.class);
        return errorHandler;
    }

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(PARTITIONS).build();
    }
}
