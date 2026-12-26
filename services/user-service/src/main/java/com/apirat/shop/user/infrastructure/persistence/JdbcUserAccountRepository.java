package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.model.Language;
import com.apirat.shop.user.domain.model.MessageSettings;
import com.apirat.shop.user.domain.model.UserAccount;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcUserAccountRepository implements UserAccountRepository {

    private static final String MATCHES = """
            WHERE deleted_at IS NULL
              AND (CAST(:text AS VARCHAR) IS NULL
                   OR username ILIKE :text OR display_name ILIKE :text OR email ILIKE :text)
              AND (CAST(:blocked AS BOOLEAN) IS NULL OR blocked = :blocked)
            """;

    private final JdbcClient jdbcClient;

    public JdbcUserAccountRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Optional<UserAccount> findByKeycloakSub(String keycloakSub) {
        return jdbcClient
                .sql("""
                        SELECT id, keycloak_sub, username, email, display_name, blocked, created_at, updated_at
                        FROM users
                        WHERE keycloak_sub = :keycloakSub
                        """)
                .param("keycloakSub", keycloakSub)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public Optional<UserAccount> findActiveByUsername(String username) {
        return jdbcClient
                .sql("""
                        SELECT id, keycloak_sub, username, email, display_name, blocked, created_at, updated_at
                        FROM users
                        WHERE lower(username) = lower(:username) AND NOT blocked AND deleted_at IS NULL
                        ORDER BY created_at DESC
                        LIMIT 1
                        """)
                .param("username", username)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public Optional<UserAccount> findByIdForUpdate(UUID id) {
        return jdbcClient.sql("""
                        SELECT id, keycloak_sub, username, email, display_name, blocked, created_at, updated_at
                        FROM users
                        WHERE id = :id
                        FOR UPDATE
                        """).param("id", id).query(this::mapRow).optional();
    }

    @Override
    public UserAccount updateBlocked(UUID id, boolean blocked, Instant updatedAt) {
        return jdbcClient
                .sql("""
                        UPDATE users
                           SET blocked = :blocked, updated_at = :updatedAt
                         WHERE id = :id
                        RETURNING id, keycloak_sub, username, email, display_name, blocked, created_at, updated_at
                        """)
                .param("blocked", blocked)
                .param("updatedAt", OffsetDateTime.ofInstant(updatedAt, java.time.ZoneOffset.UTC))
                .param("id", id)
                .query(this::mapRow)
                .single();
    }

    @Override
    public Optional<UserAccount> upsertFromIdentity(UserAccount candidate, boolean admin) {
        return jdbcClient
                .sql("""
                        INSERT INTO users
                            (id, keycloak_sub, username, email, display_name, blocked, is_admin, created_at, updated_at)
                        VALUES (:id, :keycloakSub, :username, :email, :displayName, :blocked, :admin, :createdAt,
                                :updatedAt)
                        ON CONFLICT (keycloak_sub) DO UPDATE
                            SET username = EXCLUDED.username,
                                email = EXCLUDED.email,
                                display_name = EXCLUDED.display_name,
                                is_admin = EXCLUDED.is_admin,
                                updated_at = EXCLUDED.updated_at
                            WHERE users.deleted_at IS NULL
                        RETURNING id, keycloak_sub, username, email, display_name, blocked, created_at, updated_at
                        """)
                .param("id", candidate.id())
                .param("keycloakSub", candidate.keycloakSub())
                .param("username", candidate.username())
                .param("email", candidate.email())
                .param("displayName", candidate.displayName())
                .param("blocked", candidate.blocked())
                .param("admin", admin)
                .param("createdAt", OffsetDateTime.ofInstant(candidate.createdAt(), java.time.ZoneOffset.UTC))
                .param("updatedAt", OffsetDateTime.ofInstant(candidate.updatedAt(), java.time.ZoneOffset.UTC))
                .query(this::mapRow)
                .optional();
    }

    @Override
    public List<String> findAdmins() {
        return jdbcClient
                .sql("SELECT keycloak_sub FROM users WHERE is_admin")
                .query(String.class)
                .list();
    }

    @Override
    public MessageSettings findMessageSettings(UUID id) {
        return jdbcClient
                .sql("SELECT order_emails, language FROM users WHERE id = :id")
                .param("id", id)
                .query((rs, rowNum) -> new MessageSettings(
                        rs.getBoolean("order_emails"),
                        Language.valueOf(rs.getString("language").toUpperCase(Locale.ROOT))))
                .single();
    }

    @Override
    public void updateMessageSettings(UUID id, MessageSettings settings) {
        jdbcClient
                .sql("UPDATE users SET order_emails = :orderEmails, language = :language WHERE id = :id")
                .param("orderEmails", settings.orderEmails())
                .param("language", settings.language().name().toLowerCase(Locale.ROOT))
                .param("id", id)
                .update();
    }

    @Override
    public UserPage search(UserFilter filter, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        params.put("text", filter.text() == null ? null : "%" + escapeLike(filter.text()) + "%");
        params.put("blocked", filter.blocked());
        long total = jdbcClient
                .sql("SELECT count(*) FROM users " + MATCHES)
                .params(params)
                .query(Long.class)
                .single();
        List<UserAccount> users = jdbcClient
                .sql("""
                        SELECT id, keycloak_sub, username, email, display_name, blocked, created_at, updated_at
                        FROM users
                        """ + MATCHES + "ORDER BY created_at DESC, id LIMIT :limit OFFSET :offset")
                .params(params)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query(this::mapRow)
                .list();
        return new UserPage(users, page, size, total);
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private UserAccount mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new UserAccount(
                rs.getObject("id", UUID.class),
                rs.getString("keycloak_sub"),
                rs.getString("username"),
                rs.getString("email"),
                rs.getString("display_name"),
                rs.getBoolean("blocked"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant());
    }
}
