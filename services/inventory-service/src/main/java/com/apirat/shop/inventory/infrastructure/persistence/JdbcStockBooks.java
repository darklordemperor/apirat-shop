package com.apirat.shop.inventory.infrastructure.persistence;

import com.apirat.shop.inventory.application.port.StockBooks;
import com.apirat.shop.inventory.domain.model.ReservationStatus;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcStockBooks implements StockBooks {

    private final JdbcClient jdbcClient;

    public JdbcStockBooks(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Map<UUID, Reserved> findReservations(Collection<UUID> checkoutIds) {
        Map<UUID, Reserved> found = new HashMap<>();
        if (checkoutIds.isEmpty()) {
            return found;
        }
        jdbcClient.sql("""
                        SELECT r.checkout_id, r.status, r.updated_at, i.variant_id, i.quantity
                        FROM reservations r LEFT JOIN reservation_items i ON i.checkout_id = r.checkout_id
                        WHERE r.checkout_id IN (:ids)
                        """)
                .param("ids", checkoutIds)
                .query(rs -> {
                    Reserved reserved = found.get(rs.getObject("checkout_id", UUID.class));
                    if (reserved == null) {
                        reserved = new Reserved(ReservationStatus.valueOf(rs.getString("status")), new HashMap<>(),
                                JdbcTimestamps.instant(rs, "updated_at"));
                        found.put(rs.getObject("checkout_id", UUID.class), reserved);
                    }
                    UUID variantId = rs.getObject("variant_id", UUID.class);
                    if (variantId != null) {
                        reserved.units().put(variantId, rs.getInt("quantity"));
                    }
                });
        return found;
    }

    @Override
    public Map<UUID, Map<UUID, Integer>> findUnitsBack(Collection<UUID> orderIds, Instant until) {
        Map<UUID, Map<UUID, Integer>> found = new HashMap<>();
        if (orderIds.isEmpty()) {
            return found;
        }
        jdbcClient.sql("""
                        SELECT order_id, variant_id, coalesce(sum(change) FILTER (
                            WHERE reason = 'CANCELLED' AND changed_at <= :until), 0) AS back
                        FROM stock_movements WHERE order_id IN (:ids)
                        GROUP BY order_id, variant_id HAVING bool_or(reason = 'SOLD')
                        """)
                .param("ids", orderIds)
                .param("until", JdbcTimestamps.toUtc(until))
                .query(rs -> {
                    Map<UUID, Integer> units =
                            found.computeIfAbsent(rs.getObject("order_id", UUID.class), id -> new HashMap<>());
                    if (rs.getInt("back") != 0) {
                        units.put(rs.getObject("variant_id", UUID.class), rs.getInt("back"));
                    }
                });
        return found;
    }

    @Override
    public int countMismatches() {
        return jdbcClient.sql("""
                        SELECT count(*) FROM stock_items s
                        LEFT JOIN (
                            SELECT i.variant_id, sum(i.quantity) AS units
                            FROM reservations r JOIN reservation_items i ON i.checkout_id = r.checkout_id
                            WHERE r.status = 'RESERVED' GROUP BY i.variant_id
                        ) open ON open.variant_id = s.variant_id
                        LEFT JOIN LATERAL (
                            SELECT on_hand_after FROM stock_movements m
                            WHERE m.variant_id = s.variant_id ORDER BY m.id DESC LIMIT 1
                        ) latest ON TRUE
                        WHERE s.reserved <> coalesce(open.units, 0) OR s.on_hand <> coalesce(latest.on_hand_after, s.on_hand)
                        """)
                .query(Integer.class)
                .single();
    }
}
