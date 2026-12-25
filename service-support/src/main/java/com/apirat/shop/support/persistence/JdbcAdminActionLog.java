package com.apirat.shop.support.persistence;

import com.apirat.shop.support.port.AdminActionLog;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class JdbcAdminActionLog implements AdminActionLog {

    private final JdbcClient jdbcClient;

    public JdbcAdminActionLog(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public record Entry(
            UUID id, String adminName, String action, UUID targetId, String targetName, String reason, Instant at) {}

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(Admin admin, String action, Target target, String reason, Instant at) {
        jdbcClient
                .sql("""
                        INSERT INTO admin_actions
                            (id, admin_keycloak_sub, admin_name, action, target_id, target_name, reason, created_at)
                        VALUES (:id, :sub, :name, :action, :targetId, :targetName, :reason, :at)
                        """)
                .param("id", UUID.randomUUID())
                .param("sub", admin.keycloakSub())
                .param("name", admin.name())
                .param("action", action)
                .param("targetId", target.id())
                .param("targetName", target.name())
                .param("reason", reason)
                .param("at", JdbcTimestamps.toUtc(at))
                .update();
    }

    /** Newest first. */
    public List<Entry> find(int limit, long offset) {
        return jdbcClient
                .sql("""
                        SELECT id, admin_name, action, target_id, target_name, reason, created_at
                        FROM admin_actions ORDER BY created_at DESC, id LIMIT :limit OFFSET :offset
                        """)
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, rowNum) -> new Entry(
                        rs.getObject("id", UUID.class),
                        rs.getString("admin_name"),
                        rs.getString("action"),
                        rs.getObject("target_id", UUID.class),
                        rs.getString("target_name"),
                        rs.getString("reason"),
                        JdbcTimestamps.instant(rs, "created_at")))
                .list();
    }

    public long count() {
        return jdbcClient
                .sql("SELECT count(*) FROM admin_actions")
                .query(Long.class)
                .single();
    }
}
