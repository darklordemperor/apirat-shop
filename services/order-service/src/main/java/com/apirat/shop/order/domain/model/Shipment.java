package com.apirat.shop.order.domain.model;

import java.time.Instant;
import java.util.List;

/**
 * How an order was sent, or how returned units go back. {@code trackingNumber} may be null only when the shop delivers
 * itself. {@code progress} is null when nobody follows the parcel, and empty until the carrier picks it up.
 */
public record Shipment(Carrier carrier, String trackingNumber, List<Reached> progress) {

    public record Reached(ParcelStep step, Instant at) {
    }

    public Shipment(Carrier carrier, String trackingNumber) {
        this(carrier, trackingNumber, null);
    }
}
