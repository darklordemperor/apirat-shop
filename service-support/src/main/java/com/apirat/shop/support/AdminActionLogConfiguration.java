package com.apirat.shop.support;

import com.apirat.shop.support.persistence.JdbcAdminActionLog;
import com.apirat.shop.support.web.AdminActionController;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Imported by the services in which admins decide something. It needs the table {@code admin_actions}, which each of
 * them creates in its own database.
 */
@Configuration
@Import(AdminActionController.class)
public class AdminActionLogConfiguration {

    @Bean
    public JdbcAdminActionLog adminActionLog(JdbcClient jdbcClient) {
        return new JdbcAdminActionLog(jdbcClient);
    }
}
