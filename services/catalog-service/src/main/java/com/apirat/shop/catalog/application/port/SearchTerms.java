package com.apirat.shop.catalog.application.port;

import java.time.LocalDate;
import java.util.List;

public interface SearchTerms {

    /** A customer counts once a day for a term. */
    void count(String term, String customerKeycloakSub, LocalDate day);

    void deleteBefore(LocalDate day);

    /** Like {@link #count}, for a term that finds nothing. */
    void countMissed(String term, String customerKeycloakSub, LocalDate day);

    void deleteMissedBefore(LocalDate day);

    /** Every term that contains one of the words. */
    void forgetMissed(List<String> words);

    /** What most customers searched for comes first. */
    List<Missed> findMissed(int limit);

    /** Those that most customers searched for, and at least {@code customers} of them. */
    List<String> findPopular(int customers, int limit);

    record Missed(String term, int customers) {}
}
