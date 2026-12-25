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
