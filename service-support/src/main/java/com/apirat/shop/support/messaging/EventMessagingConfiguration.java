package com.apirat.shop.support.messaging;

import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class EventMessagingConfiguration {

    @Bean
    public EventOutbox eventOutbox(JdbcClient jdbcClient, JsonMapper jsonMapper) {
        return new JdbcEventOutbox(jdbcClient, jsonMapper);
    }

    @Bean
    public OutboxPublisher outboxPublisher(
            JdbcClient jdbcClient,
            KafkaTemplate<String, String> kafkaTemplate,
            PlatformTransactionManager transactionManager,
            Clock clock
    ) {
        return new OutboxPublisher(jdbcClient, kafkaTemplate, transactionManager, clock);
    }

    @Bean
    public ProcessedEvents processedEvents(JdbcClient jdbcClient) {
        return new JdbcProcessedEvents(jdbcClient);
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        return DeadLetters.errorHandler(kafkaTemplate);
    }
}
