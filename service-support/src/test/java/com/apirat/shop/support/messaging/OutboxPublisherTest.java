package com.apirat.shop.support.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class OutboxPublisherTest {

    @Test
    void eventsOfOneKeyNeverGoOutTogether() {
        List<String> events = List.of("a1", "b1", "a2", "c1", "a3", "b2");

        assertEquals(
                List.of(List.of("a1", "b1", "c1"), List.of("a2", "b2"), List.of("a3")),
                OutboxPublisher.rounds(events, event -> event.substring(0, 1)));
    }
}
