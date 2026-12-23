package com.apirat.shop.catalog.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReviewTest {

    @Test
    void namesAreShortenedSoThatNobodyIsRecognized() {
        assertThat(Review.shortened("somchai@example.com")).isEqualTo("s***m");
        assertThat(Review.shortened("ab")).isEqualTo("a***b");
        assertThat(Review.shortened("a")).isEqualTo("a***");
        assertThat(Review.shortened("😀x😀")).isEqualTo("😀***😀");
    }

    @Test
    void theAverageHasOneDecimal() {
        assertThat(new Rating(3, 14).average()).isEqualByComparingTo("4.7");
        assertThat(new Rating(0, 0).average()).isNull();
    }
}
