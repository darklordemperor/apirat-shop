package com.apirat.shop.user.infrastructure.config;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.ChatChangedEvent;
import com.apirat.shop.contracts.events.ChatMessageSentEvent;
import com.apirat.shop.contracts.events.CouponExpiringEvent;
import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.contracts.events.NotificationCreatedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.ProductNewsEvent;
import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.ShopStaffChangedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.support.messaging.DeadLetters;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

@Configuration
public class UserMessagingConfiguration {

    private static final int PARTITIONS = 3;

    @Bean
    public NewTopic sellerApprovedTopic() {
        return TopicBuilder.name(SellerApprovedEvent.TOPIC)
                .partitions(PARTITIONS)
                .build();
    }

    @Bean
    public NewTopic userBlockedTopic() {
        return TopicBuilder.name(UserBlockedEvent.TOPIC).partitions(PARTITIONS).build();
    }

    @Bean
    public NewTopic shopStaffChangedTopic() {
        return TopicBuilder.name(ShopStaffChangedEvent.TOPIC)
                .partitions(PARTITIONS)
                .build();
    }

    @Bean
    public NewTopic accountDeletedTopic() {
        return TopicBuilder.name(AccountDeletedEvent.TOPIC)
                .partitions(PARTITIONS)
                .build();
    }

    @Bean
    public NewTopic notificationCreatedTopic() {
        return TopicBuilder.name(NotificationCreatedEvent.TOPIC)
                .partitions(PARTITIONS)
                .build();
    }

    /** Consumed topics are declared too, so services can start in any order. */
    @Bean
    public KafkaAdmin.NewTopics consumedTopics() {
        return new KafkaAdmin.NewTopics(
                TopicBuilder.name(OrderChangedEvent.TOPIC)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(OrderChangedEvent.TOPIC + DeadLetters.SUFFIX)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(ExchangeChangedEvent.TOPIC)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(ExchangeChangedEvent.TOPIC + DeadLetters.SUFFIX)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(ChatChangedEvent.TOPIC).partitions(PARTITIONS).build(),
                TopicBuilder.name(ChatMessageSentEvent.TOPIC)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(ChatMessageSentEvent.TOPIC + DeadLetters.SUFFIX)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(CouponExpiringEvent.TOPIC)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(CouponExpiringEvent.TOPIC + DeadLetters.SUFFIX)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(ProductNewsEvent.TOPIC).partitions(PARTITIONS).build(),
                TopicBuilder.name(ProductNewsEvent.TOPIC + DeadLetters.SUFFIX)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(SubscriptionPurchaseChangedEvent.TOPIC)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(PaymentDecidedEvent.TOPIC)
                        .partitions(PARTITIONS)
                        .build(),
                TopicBuilder.name(PaymentDecidedEvent.TOPIC + DeadLetters.SUFFIX)
                        .partitions(PARTITIONS)
                        .build());
    }
}
