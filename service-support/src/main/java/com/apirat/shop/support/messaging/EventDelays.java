package com.apirat.shop.support.messaging;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.Duration;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.listener.RecordInterceptor;

/**
 * Measures how long an event takes from the change in one service until another one has worked on it: the wait in the
 * outbox, the way through Kafka and the work itself, retries included.
 */
public class EventDelays implements RecordInterceptor<Object, Object> {

    private static final String CREATED_AT = "created-at";

    private final MeterRegistry registry;
    private final Clock clock;

    public EventDelays(MeterRegistry registry, Clock clock) {
        this.registry = registry;
        this.clock = clock;
    }

    static void stamp(ProducerRecord<String, String> event, long createdAtMillis) {
        event.headers()
                .add(
                        CREATED_AT,
                        ByteBuffer.allocate(Long.BYTES).putLong(createdAtMillis).array());
    }

    @Override
    public ConsumerRecord<Object, Object> intercept(
            ConsumerRecord<Object, Object> event, Consumer<Object, Object> consumer) {
        return event;
    }

    @Override
    public void success(ConsumerRecord<Object, Object> event, Consumer<Object, Object> consumer) {
        Header createdAt = event.headers().lastHeader(CREATED_AT);
        // Replayed dead letters have none: how long an admin took is not the delay of the system
        if (createdAt != null && createdAt.value().length == Long.BYTES) {
            Timer.builder("apirat.event.delay")
                    .description("Time from a change until another service has worked on its event")
                    .tag("topic", event.topic())
                    .register(registry)
                    .record(Duration.ofMillis(Math.max(
                            0,
                            clock.millis() - ByteBuffer.wrap(createdAt.value()).getLong())));
        }
    }
}
