package com.apirat.shop.catalog.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AutoReplyTest {

    /** 2026-12-28 is a Monday. */
    private static boolean isOpen(String opensAt, String closesAt, String localTime) {
        return new AutoReply("Closed", Set.of(DayOfWeek.MONDAY), LocalTime.parse(opensAt), LocalTime.parse(closesAt))
                .isOpen(LocalDateTime.parse(localTime).atZone(Holiday.ZONE).toInstant());
    }

    @Test
    void opensAndClosesOnTheSameDay() {
        assertThat(isOpen("09:00", "18:00", "2026-12-28T08:59")).isFalse();
        assertThat(isOpen("09:00", "18:00", "2026-12-28T09:00")).isTrue();
        assertThat(isOpen("09:00", "18:00", "2026-12-28T17:59")).isTrue();
        assertThat(isOpen("09:00", "18:00", "2026-12-28T18:00")).isFalse();
        assertThat(isOpen("09:00", "18:00", "2026-12-29T10:00")).isFalse();
    }

    @Test
    void staysOpenUntilTheNextDay() {
        assertThat(isOpen("18:00", "02:00", "2026-12-28T01:00")).isFalse();
        assertThat(isOpen("18:00", "02:00", "2026-12-28T18:00")).isTrue();
        assertThat(isOpen("18:00", "02:00", "2026-12-29T01:59")).isTrue();
        assertThat(isOpen("18:00", "02:00", "2026-12-29T02:00")).isFalse();
        assertThat(isOpen("18:00", "02:00", "2026-12-29T18:00")).isFalse();
    }

    @Test
    void theSameTimeTwiceIsAWholeDay() {
        assertThat(isOpen("08:00", "08:00", "2026-12-28T07:59")).isFalse();
        assertThat(isOpen("08:00", "08:00", "2026-12-28T08:00")).isTrue();
        assertThat(isOpen("08:00", "08:00", "2026-12-29T07:59")).isTrue();
        assertThat(isOpen("08:00", "08:00", "2026-12-29T08:00")).isFalse();
    }
}
