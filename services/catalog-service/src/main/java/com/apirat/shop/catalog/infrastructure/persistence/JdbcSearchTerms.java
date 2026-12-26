package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.SearchTerms;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSearchTerms implements SearchTerms {

    private final JdbcClient jdbcClient;

    public JdbcSearchTerms(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void count(String term, String customerKeycloakSub, LocalDate day) {
        jdbcClient
                .sql("""
                        INSERT INTO search_terms (day, term, customer_keycloak_sub) VALUES (:day, :term, :sub)
                        ON CONFLICT DO NOTHING
                        """)
                .param("day", day)
                .param("term", term)
                .param("sub", customerKeycloakSub)
                .update();
    }

    @Override
    public void deleteBefore(LocalDate day) {
        jdbcClient
                .sql("DELETE FROM search_terms WHERE day < :day")
                .param("day", day)
                .update();
    }

    @Override
    public void countMissed(String term, String customerKeycloakSub, LocalDate day) {
        jdbcClient
                .sql("""
                        INSERT INTO missed_searches (day, term, customer_keycloak_sub) VALUES (:day, :term, :sub)
                        ON CONFLICT DO NOTHING
                        """)
                .param("day", day)
                .param("term", term)
                .param("sub", customerKeycloakSub)
                .update();
    }

    @Override
    public void deleteMissedBefore(LocalDate day) {
        jdbcClient
                .sql("DELETE FROM missed_searches WHERE day < :day")
                .param("day", day)
                .update();
    }

    @Override
    public void forgetMissed(List<String> words) {
        jdbcClient.sql("""
                        DELETE FROM missed_searches
                        WHERE EXISTS (SELECT 1 FROM unnest(CAST(:words AS TEXT[])) word WHERE position(word IN term) > 0)
                        """).param("words", words.toArray(String[]::new)).update();
    }

    @Override
    public List<Missed> findMissed(int limit) {
        return jdbcClient.sql("""
                        SELECT term, count(DISTINCT customer_keycloak_sub) AS customers FROM missed_searches
                        GROUP BY term ORDER BY customers DESC, max(day) DESC, term LIMIT :limit
                        """).param("limit", limit).query(Missed.class).list();
    }

    @Override
    public List<String> findPopular(int customers, int limit) {
        return jdbcClient
                .sql("""
                        SELECT term FROM search_terms
                        GROUP BY term
                        HAVING count(DISTINCT customer_keycloak_sub) >= :customers
                        ORDER BY count(DISTINCT customer_keycloak_sub) DESC, term
                        LIMIT :limit
                        """)
                .param("customers", customers)
                .param("limit", limit)
                .query(String.class)
                .list();
    }
}
