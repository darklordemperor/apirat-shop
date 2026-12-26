package com.apirat.shop.order.domain.model;

import java.time.Instant;

/** Paid to the carrier on delivery. {@code collectedAt} is null until then. */
public record Cash(Instant collectedAt) {}
