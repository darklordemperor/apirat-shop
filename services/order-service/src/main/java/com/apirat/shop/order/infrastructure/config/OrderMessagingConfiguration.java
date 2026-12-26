package com.apirat.shop.order.infrastructure.config;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.CashCollectedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.CouponExpiringEvent;
import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.contracts.events.ExchangeStockDecidedEvent;
import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.contracts.events.OrderReturnedEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.contracts.events.ReturnRestockedEvent;
import com.apirat.shop.contracts.events.SaleUnitsClaimedEvent;
import com.apirat.shop.contracts.events.ShopStaffChangedEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.support.messaging.DeadLetters;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

@Configuration
public class OrderMessagingConfiguration {

    private static final int PARTITIONS = 3;

    /** Consumed topics are declared too, so services can start in any order. */
    @Bean
    public KafkaAdmin.NewTopics orderTopics() {
        return new KafkaAdmin.NewTopics(
                topic(AccountDeletedEvent.TOPIC),
                topic(AccountDeletedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(CheckoutStatusChangedEvent.TOPIC),
                topic(StockReservationDecidedEvent.TOPIC),
                topic(StockReservationDecidedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(ShopStaffChangedEvent.TOPIC),
                topic(ShopStaffChangedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(PaymentDecidedEvent.TOPIC),
                topic(PaymentDecidedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(OrderCancelledEvent.TOPIC),
                topic(CashCollectedEvent.TOPIC),
                topic(OrderReturnedEvent.TOPIC),
                topic(ReturnRestockedEvent.TOPIC),
                topic(ExchangeChangedEvent.TOPIC),
                topic(ExchangeStockDecidedEvent.TOPIC),
                topic(ExchangeStockDecidedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(OrderCompletedEvent.TOPIC),
                topic(OrderChangedEvent.TOPIC),
                topic(OrderBooksEvent.TOPIC),
                topic(CouponExpiringEvent.TOPIC),
                topic(SaleUnitsClaimedEvent.TOPIC),
                topic(RefundStatusChangedEvent.TOPIC),
                topic(RefundStatusChangedEvent.TOPIC + DeadLetters.SUFFIX),
                topic(UserBlockedEvent.TOPIC),
                topic(UserBlockedEvent.TOPIC + DeadLetters.SUFFIX));
    }

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(PARTITIONS).build();
    }
}
