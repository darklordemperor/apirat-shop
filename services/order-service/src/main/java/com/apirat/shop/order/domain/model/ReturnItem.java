package com.apirat.shop.order.domain.model;

import java.util.UUID;

/** {@code restocked} is how many of the returned units the seller put back on sale. */
public record ReturnItem(UUID variantId, int quantity, int restocked) {
}
