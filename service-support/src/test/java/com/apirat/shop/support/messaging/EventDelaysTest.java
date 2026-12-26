package com.apirat.shop.support.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;

class EventDelaysTest {

    private static final Instant NOW = Instant.parse("2026-12-24T03:00:00Z");

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final EventDelays delays = new EventDelays(registry, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void measuresFromTheChangeUntilTheWorkIsDone() {
        ProducerRecord<String, String> sent = new ProducerRecord<>("orders", "key", "{}");
        EventDelays.stamp(sent, NOW.minusMillis(1_500).toEpochMilli());
        ConsumerRecord<Object, Object> received = new ConsumerRecord<>("orders", 0, 0, "key", "{}");
        sent.headers().forEach(received.headers()::add);

        delays.success(received, null);

        Timer timer = registry.get("apirat.event.delay").tag("topic", "orders").timer();
        assertEquals(1, timer.count());
        assertEquals(1_500, timer.totalTime(TimeUnit.MILLISECONDS));
    }

    @Test
    void leavesOutEventsWithoutATime() {
        delays.success(new ConsumerRecord<>("orders", 0, 0, "key", "{}"), null);

        assertNull(registry.find("apirat.event.delay").timer());
    }
}
