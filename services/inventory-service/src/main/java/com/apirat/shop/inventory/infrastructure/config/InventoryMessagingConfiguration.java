package com.apirat.shop.inventory.infrastructure.config;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.contracts.events.ExchangeStockDecidedEvent;
import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.ProductStockChangedEvent;
import com.apirat.shop.contracts.events.ReturnRestockedEvent;
import com.apirat.shop.contracts.events.ShopStaffChangedEvent;
import com.apirat.shop.contracts.events.StockLowEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import com.apirat.shop.support.messaging.DeadLetters;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

@Configuration
public class InventoryMessagingConfiguration {

    private static final int PARTITIONS = 3;

    /** Consumed topics are declared too, so services can start in any order. */
    @Bean
    public KafkaAdmin.NewTopics inventoryTopics() {
        return new KafkaAdmin.NewTopics(
                topic(StockReservationDecidedEvent.TOPIC),
                topic(ProductStockChangedEvent.TOPIC),
                topic(StockLowEvent.TOPIC),
                topic(ShopStaffChangedEvent.TOPIC),
                topic(ShopStaffChangedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(AccountDeletedEvent.TOPIC),
                topic(AccountDeletedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(VariantCreatedEvent.TOPIC),
                topic(VariantCreatedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(CheckoutStatusChangedEvent.TOPIC),
                topic(CheckoutStatusChangedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(ExchangeChangedEvent.TOPIC),
                topic(ExchangeChangedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(ExchangeStockDecidedEvent.TOPIC),
                topic(ReturnRestockedEvent.TOPIC),
                topic(ReturnRestockedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(OrderBooksEvent.TOPIC),
                topic(OrderBooksEvent.TOPIC + DeadLetters.SUFFIX),
                topic(OrderCancelledEvent.TOPIC),
                topic(OrderCancelledEvent.TOPIC + DeadLetters.SUFFIX));
    }

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(PARTITIONS).build();
    }
}
