package com.apirat.shop.inventory.application.port;

import java.time.Instant;
import java.util.UUID;

public interface ProcessedEvents {

    /** Records the event in the current transaction. Returns false when it was already processed. */
    boolean markProcessed(UUID eventId, String eventType, Instant processedAt);
}
