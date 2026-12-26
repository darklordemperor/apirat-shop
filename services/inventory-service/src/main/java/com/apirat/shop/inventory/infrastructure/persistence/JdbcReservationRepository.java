package com.apirat.shop.inventory.infrastructure.persistence;

import com.apirat.shop.inventory.application.port.ReservationRepository;
import com.apirat.shop.inventory.domain.model.ReservationStatus;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcReservationRepository implements ReservationRepository {

    private final JdbcClient jdbcClient;

    public JdbcReservationRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean insert(UUID checkoutId, ReservationStatus status, Map<UUID, Integer> quantities, Instant createdAt) {
        boolean inserted = jdbcClient
                        .sql("""
                        INSERT INTO reservations (checkout_id, status, created_at, updated_at)
                        VALUES (:id, :status, :now, :now)
                        ON CONFLICT (checkout_id) DO NOTHING
                        """)
                        .param("id", checkoutId)
                        .param("status", status.name())
                        .param("now", JdbcTimestamps.toUtc(createdAt))
                        .update()
                == 1;
        if (inserted) {
            quantities.forEach((variantId, quantity) -> jdbcClient
                    .sql("""
                            INSERT INTO reservation_items (checkout_id, variant_id, quantity)
                            VALUES (:id, :variantId, :quantity)
                            """)
                    .param("id", checkoutId)
                    .param("variantId", variantId)
                    .param("quantity", quantity)
                    .update());
        }
        return inserted;
    }

    @Override
    public boolean close(UUID checkoutId, ReservationStatus finalStatus, Instant updatedAt) {
        return jdbcClient
                        .sql("""
                        UPDATE reservations SET status = :status, updated_at = :now
                        WHERE checkout_id = :id AND status = 'RESERVED'
                        """)
                        .param("status", finalStatus.name())
                        .param("now", JdbcTimestamps.toUtc(updatedAt))
                        .param("id", checkoutId)
                        .update()
                == 1;
    }

    @Override
    public Map<UUID, Integer> findQuantities(UUID checkoutId) {
        Map<UUID, Integer> quantities = new LinkedHashMap<>();
        jdbcClient
                .sql("SELECT variant_id, quantity FROM reservation_items WHERE checkout_id = :id")
                .param("id", checkoutId)
                .query(rs -> {
                    quantities.put(rs.getObject("variant_id", UUID.class), rs.getInt("quantity"));
                });
        return quantities;
    }
}
