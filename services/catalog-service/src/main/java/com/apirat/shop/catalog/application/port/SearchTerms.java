package com.apirat.shop.catalog.application.port;

import java.time.LocalDate;
import java.util.List;

public interface SearchTerms {

    /** A customer counts once a day for a term. */
    void count(String term, String customerKeycloakSub, LocalDate day);

    void deleteBefore(LocalDate day);

    /** Those that most customers searched for, and at least {@code customers} of them. */
    List<String> findPopular(int customers, int limit);
}
