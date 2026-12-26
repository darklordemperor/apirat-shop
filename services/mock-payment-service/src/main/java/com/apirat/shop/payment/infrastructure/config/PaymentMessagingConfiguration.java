package com.apirat.shop.payment.infrastructure.config;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.CashCollectedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.contracts.events.OrderReturnedEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
import com.apirat.shop.support.messaging.DeadLetters;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

@Configuration
public class PaymentMessagingConfiguration {

    private static final int PARTITIONS = 3;

    /** Consumed topics are declared too, so services can start in any order. */
    @Bean
    public KafkaAdmin.NewTopics paymentTopics() {
        return new KafkaAdmin.NewTopics(
                topic(AccountDeletedEvent.TOPIC),
                topic(AccountDeletedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(PaymentDecidedEvent.TOPIC),
                topic(CheckoutStatusChangedEvent.TOPIC),
                topic(CheckoutStatusChangedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(SubscriptionPurchaseChangedEvent.TOPIC),
                topic(SubscriptionPurchaseChangedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(RefundStatusChangedEvent.TOPIC),
                topic(OrderBooksEvent.TOPIC),
                topic(OrderBooksEvent.TOPIC + DeadLetters.SUFFIX),
                topic(CashCollectedEvent.TOPIC),
                topic(CashCollectedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(OrderCancelledEvent.TOPIC),
                topic(OrderCancelledEvent.TOPIC + DeadLetters.SUFFIX),
                topic(OrderReturnedEvent.TOPIC),
                topic(OrderReturnedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(OrderCompletedEvent.TOPIC),
                topic(OrderCompletedEvent.TOPIC + DeadLetters.SUFFIX));
    }

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(PARTITIONS).build();
    }
}
