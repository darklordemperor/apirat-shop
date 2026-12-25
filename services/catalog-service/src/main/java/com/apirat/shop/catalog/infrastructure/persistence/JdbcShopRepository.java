package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.catalog.domain.model.Holiday;
import com.apirat.shop.catalog.domain.model.ShippingOption;
import com.apirat.shop.catalog.domain.model.Shop;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcShopRepository implements ShopRepository {

    private static final String COLUMNS = """
            id, owner_user_id, owner_keycloak_sub, name, description, shipping_options, free_shipping_from,
            is_mall, seller_blocked,
            (SELECT count(*) FROM shop_followers f WHERE f.shop_id = shops.id) AS followers, closed_from, opens_on,
            created_at
            """;

    private final JdbcClient jdbcClient;
    private final ShippingOptionsJson optionsJson;

    public JdbcShopRepository(JdbcClient jdbcClient, ShippingOptionsJson optionsJson) {
        this.jdbcClient = jdbcClient;
        this.optionsJson = optionsJson;
    }

    @Override
    public Optional<Shop> findById(UUID id) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + " FROM shops WHERE id = :id")
                .param("id", id)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public Optional<Shop> findByOwner(String ownerKeycloakSub) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + " FROM shops WHERE owner_keycloak_sub = :sub")
                .param("sub", ownerKeycloakSub)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public Shop updateShipping(UUID id, List<ShippingOption> options, BigDecimal freeFrom, Instant updatedAt) {
        return jdbcClient
                .sql("""
                        UPDATE shops
                           SET shipping_options = CAST(:options AS JSONB), free_shipping_from = :freeFrom,
                               updated_at = :updatedAt
                         WHERE id = :id
                        RETURNING
                        """ + COLUMNS)
                .param("options", optionsJson.write(options))
                .param("freeFrom", freeFrom)
                .param("updatedAt", JdbcTimestamps.toUtc(updatedAt))
                .param("id", id)
                .query(this::mapRow)
                .single();
    }

    @Override
    public Shop updateProfile(UUID id, String name, String description, Instant updatedAt) {
        return jdbcClient
                .sql("""
                        UPDATE shops
                           SET name = :name, description = :description, updated_at = :updatedAt
                         WHERE id = :id
                        RETURNING
                        """ + COLUMNS)
                .param("name", name)
                .param("description", description)
                .param("updatedAt", JdbcTimestamps.toUtc(updatedAt))
                .param("id", id)
                .query(this::mapRow)
                .single();
    }

    @Override
    public Shop updateHoliday(UUID id, Holiday holiday, Instant updatedAt) {
        return jdbcClient
                .sql("""
                        UPDATE shops
                           SET closed_from = CAST(:closedFrom AS DATE), opens_on = CAST(:opensOn AS DATE),
                               updated_at = :updatedAt
                         WHERE id = :id
                        RETURNING
                        """ + COLUMNS)
                .param("closedFrom", holiday == null ? null : holiday.closedFrom())
                .param("opensOn", holiday == null ? null : holiday.opensOn())
                .param("updatedAt", JdbcTimestamps.toUtc(updatedAt))
                .param("id", id)
                .query(this::mapRow)
                .single();
    }

    @Override
    public Shop setMall(UUID id, boolean mall, Instant updatedAt) {
        return jdbcClient
                .sql("""
                        UPDATE shops
                           SET is_mall = :mall, updated_at = :updatedAt
                         WHERE id = :id
                        RETURNING
                        """ + COLUMNS)
                .param("mall", mall)
                .param("updatedAt", JdbcTimestamps.toUtc(updatedAt))
                .param("id", id)
                .query(this::mapRow)
                .single();
    }

    @Override
    public void lockOwner(UUID ownerUserId) {
        // The row may not exist yet, so lock on the user id itself instead of a table row
        jdbcClient
                .sql("SELECT CAST(pg_advisory_xact_lock(hashtextextended(:userId, 0)) AS TEXT)")
                .param("userId", ownerUserId.toString())
                .query(String.class)
                .list();
    }

    @Override
    public void insertApproved(
            UUID id, UUID ownerUserId, String ownerKeycloakSub, String name, String description, Instant approvedAt) {
        jdbcClient
                .sql("""
                        INSERT INTO shops
                            (id, owner_user_id, owner_keycloak_sub, name, description, seller_blocked, created_at, updated_at)
                        VALUES
                            (:id, :ownerUserId, :ownerSub, :name, :description,
                             COALESCE((SELECT blocked FROM user_block_states WHERE user_id = :ownerUserId), FALSE),
                             :approvedAt, :approvedAt)
                        ON CONFLICT (id) DO NOTHING
                        """)
                .param("id", id)
                .param("ownerUserId", ownerUserId)
                .param("ownerSub", ownerKeycloakSub)
                .param("name", name)
                .param("description", description)
                .param("approvedAt", JdbcTimestamps.toUtc(approvedAt))
                .update();
    }

    @Override
    public void applyOwnerBlockState(UUID ownerUserId, boolean blocked, Instant changedAt) {
        int applied = jdbcClient
                .sql("""
                        INSERT INTO user_block_states AS state (user_id, blocked, updated_at)
                        VALUES (:userId, :blocked, :changedAt)
                        ON CONFLICT (user_id) DO UPDATE
                            SET blocked = EXCLUDED.blocked, updated_at = EXCLUDED.updated_at
                            WHERE state.updated_at < EXCLUDED.updated_at
                        """)
                .param("userId", ownerUserId)
                .param("blocked", blocked)
                .param("changedAt", JdbcTimestamps.toUtc(changedAt))
                .update();
        if (applied == 1) {
            jdbcClient
                    .sql("""
                            UPDATE shops
                               SET seller_blocked = :blocked, updated_at = :changedAt
                             WHERE owner_user_id = :userId
                            """)
                    .param("blocked", blocked)
                    .param("changedAt", JdbcTimestamps.toUtc(changedAt))
                    .param("userId", ownerUserId)
                    .update();
        }
    }

    static Holiday holiday(ResultSet rs) throws SQLException {
        LocalDate closedFrom = rs.getObject("closed_from", LocalDate.class);
        return closedFrom == null ? null : new Holiday(closedFrom, rs.getObject("opens_on", LocalDate.class));
    }

    private Shop mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new Shop(
                rs.getObject("id", UUID.class),
                rs.getObject("owner_user_id", UUID.class),
                rs.getString("owner_keycloak_sub"),
                rs.getString("name"),
                rs.getString("description"),
                optionsJson.read(rs.getString("shipping_options")),
                rs.getBigDecimal("free_shipping_from"),
                rs.getBoolean("is_mall"),
                rs.getBoolean("seller_blocked"),
                rs.getInt("followers"),
                holiday(rs),
                JdbcTimestamps.instant(rs, "created_at"));
    }
}
