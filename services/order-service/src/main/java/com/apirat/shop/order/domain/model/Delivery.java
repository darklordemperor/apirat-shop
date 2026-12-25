package com.apirat.shop.order.domain.model;

import java.time.LocalDate;

/**
 * How the customer wants an order to be sent, and how much it weighs. The shop decides about {@link Carrier#OTHER}.
 * {@code shipsOn} is null unless something in it was ordered before the shop had it; the shop starts to send on that day.
 */
public record Delivery(Carrier carrier, int weightGrams, LocalDate shipsOn) {

    public boolean allows(Carrier used) {
        return carrier == Carrier.OTHER || carrier == used;
    }
}
