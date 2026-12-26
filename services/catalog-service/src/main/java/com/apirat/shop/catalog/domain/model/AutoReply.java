package com.apirat.shop.catalog.domain.model;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Set;

/**
 * What a shop answers by itself while it is closed. It is open on {@code openDays} from {@code opensAt} until
 * {@code closesAt} in Thailand: until the next day when that is earlier, and for 24 hours when both are the same.
 */
public record AutoReply(String text, Set<DayOfWeek> openDays, LocalTime opensAt, LocalTime closesAt) {

    public boolean isOpen(Instant now) {
        ZonedDateTime local = now.atZone(Holiday.ZONE);
        LocalTime time = local.toLocalTime();
        boolean overnight = !closesAt.isAfter(opensAt);
        if (openDays.contains(local.getDayOfWeek())
                && !time.isBefore(opensAt)
                && (overnight || time.isBefore(closesAt))) {
            return true;
        }
        return overnight && openDays.contains(local.getDayOfWeek().minus(1)) && time.isBefore(closesAt);
    }
}
