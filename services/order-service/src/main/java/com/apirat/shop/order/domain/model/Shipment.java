package com.apirat.shop.order.domain.model;

/**
 * How an order was sent. {@code trackingNumber} may be null only when the shop delivers itself.
 */
public record Shipment(Carrier carrier, String trackingNumber) {
}
