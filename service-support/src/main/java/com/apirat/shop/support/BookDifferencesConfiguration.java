package com.apirat.shop.support;

import com.apirat.shop.support.books.BookDifferenceController;
import com.apirat.shop.support.books.JdbcBookDifferences;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Imported by the services that compare their records with those of order-service. It needs the tables
 * {@code book_differences} and {@code book_checks}, which each of them creates in its own database.
 */
@Configuration
@Import(BookDifferenceController.class)
public class BookDifferencesConfiguration {

    @Bean
    public JdbcBookDifferences bookDifferences(JdbcClient jdbcClient, Clock clock) {
        return new JdbcBookDifferences(jdbcClient, clock);
    }
}
