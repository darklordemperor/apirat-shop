package com.apirat.shop.user.infrastructure.config;

import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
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
public class UserMessagingConfiguration {

    public static final String DEAD_LETTER_SUFFIX = "-dlt";
    private static final int PARTITIONS = 3;

    @Bean
    public NewTopic sellerApprovedTopic() {
        return TopicBuilder.name(SellerApprovedEvent.TOPIC).partitions(PARTITIONS).build();
    }

    @Bean
    public NewTopic userBlockedTopic() {
        return TopicBuilder.name(UserBlockedEvent.TOPIC).partitions(PARTITIONS).build();
    }

    /** Consumed topics are declared too, so services can start in any order. */
    @Bean
    public KafkaAdmin.NewTopics subscriptionTopics() {
        return new KafkaAdmin.NewTopics(
                TopicBuilder.name(SubscriptionPurchaseChangedEvent.TOPIC).partitions(PARTITIONS).build(),
                TopicBuilder.name(PaymentDecidedEvent.TOPIC).partitions(PARTITIONS).build(),
                TopicBuilder.name(PaymentDecidedEvent.TOPIC + DEAD_LETTER_SUFFIX).partitions(PARTITIONS).build());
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
}
