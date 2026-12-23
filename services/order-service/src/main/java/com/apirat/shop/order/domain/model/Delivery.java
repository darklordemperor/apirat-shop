package com.apirat.shop.order.domain.model;

/**
 * How the customer wants an order to be sent, and how much it weighs. The shop decides about {@link Carrier#OTHER}.
 */
public record Delivery(Carrier carrier, int weightGrams) {

    public boolean allows(Carrier used) {
        return carrier == Carrier.OTHER || carrier == used;
    }
}
