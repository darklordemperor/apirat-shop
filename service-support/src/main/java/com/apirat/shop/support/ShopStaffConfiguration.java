package com.apirat.shop.support;

import com.apirat.shop.support.staff.ShopStaffDirectory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Imported by the services with endpoints for the staff of a shop. It needs the table {@code shop_staff}, and a
 * {@link com.apirat.shop.support.staff.ShopStaffFilter} in the security rules. The service itself listens for changes.
 */
@Configuration
public class ShopStaffConfiguration {

    @Bean
    public ShopStaffDirectory shopStaffDirectory(JdbcClient jdbcClient) {
        return new ShopStaffDirectory(jdbcClient);
    }
}
