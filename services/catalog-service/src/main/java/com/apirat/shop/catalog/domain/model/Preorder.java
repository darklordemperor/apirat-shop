package com.apirat.shop.catalog.domain.model;

import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import java.time.LocalDate;

/**
 * Products that are sold before the shop has them. The shop says from which day on it sends them, and with the stock how
 * many it accepts. From that day on it is a product like any other.
 */
public final class Preorder {

    public static final int MAX_DAYS = 180;

    private Preorder() {}

    /** Null unless the day is still to come. */
    public static LocalDate ahead(LocalDate shipsOn) {
        return shipsOn != null && shipsOn.isAfter(LocalDate.now(Holiday.ZONE)) ? shipsOn : null;
    }

    /** {@code current} is what the product has now; that can stay, also after the day has come. */
    public static void check(LocalDate shipsOn, LocalDate current, LocalDate today) {
        if (shipsOn != null
                && !shipsOn.equals(current)
                && (!shipsOn.isAfter(today) || shipsOn.isAfter(today.plusDays(MAX_DAYS)))) {
            throw new InvalidProductException(
                    "preorder-date-invalid",
                    "The shop has to start sending after today, and within %d days".formatted(MAX_DAYS));
        }
    }
}
