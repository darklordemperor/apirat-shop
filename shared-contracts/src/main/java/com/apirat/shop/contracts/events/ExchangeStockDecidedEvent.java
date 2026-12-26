package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/** Emitted by inventory-service: whether the replacement of an exchange is kept for the customer, or sold out. */
public record ExchangeStockDecidedEvent(UUID exchangeId, UUID orderId, boolean reserved, Instant decidedAt) {

    public static final String TOPIC = "inventory.exchange-stock-decided.v1";
}
