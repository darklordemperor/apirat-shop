package com.apirat.shop.catalog.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SynonymGroupTest {

    private static final SynonymGroup PHONE = group("มือถือ", "โทรศัพท์", "smartphone");
    private static final SynonymGroup TV = group("tv", "โทรทัศน์");
    private static final SynonymGroup FRYER = group("air fryer", "หม้อทอดไร้น้ำมัน");

    private static SynonymGroup group(String... words) {
        return new SynonymGroup(UUID.randomUUID(), List.of(words));
    }

    private static List<String> expand(String text) {
        return SynonymGroup.expand(text, List.of(PHONE, TV, FRYER), 6);
    }

    @Test
    void aWordStandsForTheOthersOfItsGroup() {
        assertThat(expand("เคสมือถือ สีดำ"))
                .containsExactly("เคสมือถือ สีดำ", "เคสโทรศัพท์ สีดำ", "เคสsmartphone สีดำ");
        assertThat(expand("Air Fryer 5L")).containsExactly("air fryer 5l", "หม้อทอดไร้น้ำมัน 5l");
        assertThat(expand("chair")).containsExactly("chair");
    }

    @Test
    void aPartOfALatinWordIsNotTheWord() {
        assertThat(expand("cctv")).containsExactly("cctv");
        assertThat(expand("tv4")).containsExactly("tv4");
        assertThat(expand("cctv tv")).containsExactly("cctv tv", "cctv โทรทัศน์");
        assertThat(expand("จอtv")).containsExactly("จอtv", "จอโทรทัศน์");
    }

    @Test
    void severalGroupsCombineUpToTheLimit() {
        assertThat(expand("tv มือถือ"))
                .containsExactly(
                        "tv มือถือ",
                        "tv โทรศัพท์",
                        "tv smartphone",
                        "โทรทัศน์ มือถือ",
                        "โทรทัศน์ โทรศัพท์",
                        "โทรทัศน์ smartphone");
        assertThat(SynonymGroup.expand("tv มือถือ", List.of(PHONE, TV), 2)).containsExactly("tv มือถือ", "tv โทรศัพท์");
    }
}
