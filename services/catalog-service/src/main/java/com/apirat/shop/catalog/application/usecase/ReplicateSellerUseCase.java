package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Applies user-service events to the local shop copy, exactly once per event id.
 */
public class ReplicateSellerUseCase {

    private final ShopRepository shops;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReplicateSellerUseCase(
            ShopRepository shops, ProcessedEvents processedEvents, TransactionRunner transactions, Clock clock) {
        this.shops = shops;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onSellerApproved(UUID eventId, SellerApprovedEvent event) {
        applyOnce(
                eventId,
                SellerApprovedEvent.TOPIC,
                event.userId(),
                () -> shops.insertApproved(
                        event.shopId(),
                        event.userId(),
                        event.keycloakSub(),
                        event.shopName(),
                        event.description(),
                        event.approvedAt()));
    }

    public void onUserBlocked(UUID eventId, UserBlockedEvent event) {
        applyOnce(
                eventId,
                UserBlockedEvent.TOPIC,
                event.userId(),
                () -> shops.applyOwnerBlockState(event.userId(), event.blocked(), event.updatedAt()));
    }

    private void applyOnce(UUID eventId, String eventType, UUID userId, Runnable change) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, eventType, Instant.now(clock))) {
                shops.lockOwner(userId);
                change.run();
            }
            return null;
        });
    }
}
