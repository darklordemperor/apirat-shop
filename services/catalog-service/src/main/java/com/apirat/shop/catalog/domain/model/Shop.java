package com.apirat.shop.catalog.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Shop as catalog-service needs it. Seller phone and pickup address stay in user-service on purpose.
 * {@code holiday} is null when none is planned; it may also be over.
 * The first of the {@code shippingOptions} is the usual one. {@code freeShippingFrom} is the amount from which an order is
 * sent that way for free; null when it never is.
 */
public record Shop(
        UUID id,
        UUID ownerUserId,
        String ownerKeycloakSub,
        String name,
        String description,
        List<ShippingOption> shippingOptions,
        BigDecimal freeShippingFrom,
        boolean mall,
        boolean sellerBlocked,
        int followers,
        Holiday holiday,
        Instant createdAt) {}
