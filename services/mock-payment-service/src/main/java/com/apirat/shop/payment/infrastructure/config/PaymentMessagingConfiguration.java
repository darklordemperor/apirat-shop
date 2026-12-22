package com.apirat.shop.payment.infrastructure.config;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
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
public class PaymentMessagingConfiguration {

    public static final String DEAD_LETTER_SUFFIX = "-dlt";
    private static final int PARTITIONS = 3;

    /** Consumed topics are declared too, so services can start in any order. */
    @Bean
    public KafkaAdmin.NewTopics paymentTopics() {
        return new KafkaAdmin.NewTopics(
                topic(PaymentDecidedEvent.TOPIC),
                topic(CheckoutStatusChangedEvent.TOPIC),
                topic(CheckoutStatusChangedEvent.TOPIC + DEAD_LETTER_SUFFIX),
                topic(SubscriptionPurchaseChangedEvent.TOPIC),
                topic(SubscriptionPurchaseChangedEvent.TOPIC + DEAD_LETTER_SUFFIX),
                topic(RefundStatusChangedEvent.TOPIC),
                topic(OrderCancelledEvent.TOPIC),
                topic(OrderCancelledEvent.TOPIC + DEAD_LETTER_SUFFIX));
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
