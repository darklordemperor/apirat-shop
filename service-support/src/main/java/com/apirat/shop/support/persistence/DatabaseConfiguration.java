package com.apirat.shop.support.persistence;

import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The time limits for everything else are in {@code database.yml}. */
@Configuration
public class DatabaseConfiguration {

    /** A migration may take as long as it needs, so it gets connections of its own without the limits of the pool. */
    @Bean
    public FlywayConfigurationCustomizer migrationsWithoutTimeLimits(JdbcConnectionDetails database) {
        return flyway -> flyway.dataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword());
    }
}
