package com.apirat.shop.user.infrastructure.config;

import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class UserMessagingConfiguration {

    private static final int PARTITIONS = 3;

    @Bean
    public NewTopic sellerApprovedTopic() {
        return TopicBuilder.name(SellerApprovedEvent.TOPIC).partitions(PARTITIONS).build();
    }

    @Bean
    public NewTopic userBlockedTopic() {
        return TopicBuilder.name(UserBlockedEvent.TOPIC).partitions(PARTITIONS).build();
    }
}
