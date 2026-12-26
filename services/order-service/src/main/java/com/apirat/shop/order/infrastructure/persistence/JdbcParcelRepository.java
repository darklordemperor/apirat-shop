package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.ParcelRepository;
import com.apirat.shop.order.domain.model.ParcelStep;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcParcelRepository implements ParcelRepository {

    private final JdbcClient jdbcClient;

    public JdbcParcelRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void start(UUID orderId, boolean returning, Instant now) {
        jdbcClient
                .sql("""
                        INSERT INTO parcels (order_id, is_return, next_step_at) VALUES (:orderId, :returning, :now)
                        ON CONFLICT DO NOTHING
                        """)
                .param("orderId", orderId)
                .param("returning", returning)
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
    }

    @Override
    public void stop(UUID orderId, boolean returning) {
        jdbcClient
                .sql("DELETE FROM parcels WHERE order_id = :orderId AND is_return = :returning")
                .param("orderId", orderId)
                .param("returning", returning)
                .update();
    }

    @Override
    public List<DueParcel> findDue(Instant now, int limit) {
        return jdbcClient
                .sql("""
                        SELECT order_id, is_return, cardinality(reached_at) AS steps FROM parcels
                        WHERE next_step_at <= :now
                        ORDER BY next_step_at
                        LIMIT :limit
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("limit", limit)
                .query((rs, row) -> new DueParcel(
                        rs.getObject("order_id", UUID.class),
                        rs.getBoolean("is_return"),
                        ParcelStep.values()[rs.getInt("steps")]))
                .list();
    }

    @Override
    public boolean reach(DueParcel parcel, Instant now, Instant nextStepAt) {
        return jdbcClient
                        .sql("""
                        UPDATE parcels
                        SET reached_at = reached_at || CAST(:now AS TIMESTAMPTZ),
                            next_step_at = CAST(:next AS TIMESTAMPTZ)
                        WHERE order_id = :orderId AND is_return = :returning AND cardinality(reached_at) = :steps
                        """)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("next", nextStepAt == null ? null : JdbcTimestamps.toUtc(nextStepAt))
                        .param("orderId", parcel.orderId())
                        .param("returning", parcel.returning())
                        .param("steps", parcel.step().ordinal())
                        .update()
                == 1;
    }
}
