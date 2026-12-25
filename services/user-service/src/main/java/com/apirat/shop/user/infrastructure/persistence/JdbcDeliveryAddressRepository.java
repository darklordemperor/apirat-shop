package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.user.application.port.DeliveryAddressRepository;
import com.apirat.shop.user.domain.model.DeliveryAddress;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcDeliveryAddressRepository implements DeliveryAddressRepository {

    private final JdbcClient jdbcClient;

    public JdbcDeliveryAddressRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<DeliveryAddress> findByUserId(UUID userId) {
        return jdbcClient
                .sql("""
                        SELECT id, user_id, recipient_name, phone, address, postal_code, is_default, created_at
                          FROM delivery_addresses
                         WHERE user_id = :userId
                         ORDER BY is_default DESC, created_at DESC, id
                        """)
                .param("userId", userId)
                .query(JdbcDeliveryAddressRepository::mapRow)
                .list();
    }

    @Override
    public void insert(DeliveryAddress address) {
        jdbcClient
                .sql("""
                        INSERT INTO delivery_addresses
                            (id, user_id, recipient_name, phone, address, postal_code, is_default, created_at)
                        VALUES (:id, :userId, :recipientName, :phone, :address, :postalCode, :isDefault, :createdAt)
                        """)
                .param("id", address.id())
                .param("userId", address.userId())
                .param("recipientName", address.recipientName())
                .param("phone", address.phone())
                .param("address", address.address())
                .param("postalCode", address.postalCode())
                .param("isDefault", address.isDefault())
                .param("createdAt", address.createdAt().atOffset(ZoneOffset.UTC))
                .update();
    }

    @Override
    public void update(DeliveryAddress address) {
        jdbcClient
                .sql("""
                        UPDATE delivery_addresses
                           SET recipient_name = :recipientName, phone = :phone, address = :address,
                               postal_code = :postalCode
                         WHERE id = :id
                        """)
                .param("recipientName", address.recipientName())
                .param("phone", address.phone())
                .param("address", address.address())
                .param("postalCode", address.postalCode())
                .param("id", address.id())
                .update();
    }

    @Override
    public void delete(UUID id) {
        jdbcClient
                .sql("DELETE FROM delivery_addresses WHERE id = :id")
                .param("id", id)
                .update();
    }

    @Override
    public void setDefault(UUID userId, UUID id) {
        // Two statements, because the unique index is checked row by row
        jdbcClient
                .sql("UPDATE delivery_addresses SET is_default = FALSE WHERE user_id = :userId AND is_default")
                .param("userId", userId)
                .update();
        jdbcClient
                .sql("UPDATE delivery_addresses SET is_default = TRUE WHERE id = :id")
                .param("id", id)
                .update();
    }

    private static DeliveryAddress mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new DeliveryAddress(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("recipient_name"),
                rs.getString("phone"),
                rs.getString("address"),
                rs.getString("postal_code"),
                rs.getBoolean("is_default"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
