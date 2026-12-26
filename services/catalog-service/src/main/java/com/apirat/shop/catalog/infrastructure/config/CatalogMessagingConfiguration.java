package com.apirat.shop.catalog.infrastructure.config;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.ChatChangedEvent;
import com.apirat.shop.contracts.events.ChatMessageSentEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.ProductNewsEvent;
import com.apirat.shop.contracts.events.ProductStockChangedEvent;
import com.apirat.shop.contracts.events.SaleUnitsClaimedEvent;
import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.ShopStaffChangedEvent;
import com.apirat.shop.contracts.events.StockLowEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import com.apirat.shop.support.messaging.DeadLetters;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

@Configuration
public class CatalogMessagingConfiguration {

    private static final int PARTITIONS = 3;

    /** Consumed topics are declared too, so this service can start before the ones that send them. */
    @Bean
    public KafkaAdmin.NewTopics catalogTopics() {
        return new KafkaAdmin.NewTopics(
                topic(AccountDeletedEvent.TOPIC),
                topic(AccountDeletedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(VariantCreatedEvent.TOPIC),
                topic(ProductNewsEvent.TOPIC),
                topic(ChatMessageSentEvent.TOPIC),
                topic(ChatChangedEvent.TOPIC),
                topic(SellerApprovedEvent.TOPIC),
                topic(SellerApprovedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(UserBlockedEvent.TOPIC),
                topic(UserBlockedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(OrderChangedEvent.TOPIC),
                topic(OrderChangedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(SaleUnitsClaimedEvent.TOPIC),
                topic(SaleUnitsClaimedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(ShopStaffChangedEvent.TOPIC),
                topic(ShopStaffChangedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(StockLowEvent.TOPIC),
                topic(StockLowEvent.TOPIC + DeadLetters.SUFFIX),
                topic(ProductStockChangedEvent.TOPIC),
                topic(ProductStockChangedEvent.TOPIC + DeadLetters.SUFFIX));
    }

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(PARTITIONS).build();
    }
}
