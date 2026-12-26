package com.apirat.shop.catalog.domain.model;

import java.time.LocalDate;
import java.time.ZoneId;

/** Days on which a shop takes no orders: from {@code closedFrom} until the day before {@code opensOn}. */
public record Holiday(LocalDate closedFrom, LocalDate opensOn) {

    /** A day begins for everybody when it begins in Thailand. */
    public static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");

    public static final int MAX_DAYS = 90;

    public boolean isOn(LocalDate day) {
        return !day.isBefore(closedFrom) && day.isBefore(opensOn);
    }
}
