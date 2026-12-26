package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.AutoReplyRepository;
import com.apirat.shop.catalog.domain.model.AutoReply;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcAutoReplyRepository implements AutoReplyRepository {

    private final JdbcClient jdbcClient;

    public JdbcAutoReplyRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Optional<AutoReply> find(UUID shopId) {
        return jdbcClient
                .sql("SELECT text, open_days, opens_at, closes_at FROM shop_auto_replies WHERE shop_id = :shopId")
                .param("shopId", shopId)
                .query(JdbcAutoReplyRepository::mapReply)
                .optional();
    }

    @Override
    public void save(UUID shopId, AutoReply reply) {
        if (reply == null) {
            jdbcClient
                    .sql("DELETE FROM shop_auto_replies WHERE shop_id = :shopId")
                    .param("shopId", shopId)
                    .update();
            return;
        }
        jdbcClient
                .sql("""
                        INSERT INTO shop_auto_replies (shop_id, text, open_days, opens_at, closes_at)
                        VALUES (:shopId, :text, :days, :opensAt, :closesAt)
                        ON CONFLICT (shop_id) DO UPDATE SET text = excluded.text, open_days = excluded.open_days,
                            opens_at = excluded.opens_at, closes_at = excluded.closes_at
                        """)
                .param("shopId", shopId)
                .param("text", reply.text())
                .param(
                        "days",
                        reply.openDays().stream()
                                .sorted()
                                .map(day -> (short) day.getValue())
                                .toArray(Short[]::new))
                .param("opensAt", reply.opensAt())
                .param("closesAt", reply.closesAt())
                .update();
    }

    @Override
    public Optional<ResponseTime> findResponseTime(UUID shopId) {
        return jdbcClient
                .sql("SELECT answered_percent, typical_minutes FROM shop_response_times WHERE shop_id = :shopId")
                .param("shopId", shopId)
                .query(ResponseTime.class)
                .optional();
    }

    @Override
    @Transactional
    public void countResponseTimes(Instant since, Instant now, int minQuestions) {
        // A question is the first of several messages in a row, and so is an answer
        jdbcClient
                .sql("""
                        WITH messages AS (
                            SELECT c.shop_id, m.conversation_id, m.id, m.from_shop, m.sent_at,
                                   lag(m.from_shop) OVER (PARTITION BY m.conversation_id ORDER BY m.id) AS after_shop
                            FROM conversations c JOIN chat_messages m ON m.conversation_id = c.id
                            WHERE c.last_message_at > :since AND NOT m.automatic
                        ), turns AS (
                            SELECT shop_id, from_shop, sent_at,
                                   lead(sent_at) OVER (PARTITION BY conversation_id ORDER BY id) - sent_at AS waited
                            FROM messages WHERE after_shop IS DISTINCT FROM from_shop
                        ), counted AS (
                            SELECT shop_id,
                                   round(100.0 * count(*) FILTER (WHERE waited <= INTERVAL '1 day') / count(*)) AS answered,
                                   round(extract(EPOCH FROM percentile_cont(0.5) WITHIN GROUP (ORDER BY waited)
                                        FILTER (WHERE waited <= INTERVAL '1 day')) / 60) AS minutes
                            FROM turns
                            WHERE NOT from_shop AND sent_at > :since
                              AND (waited IS NOT NULL OR sent_at < CAST(:now AS TIMESTAMPTZ) - INTERVAL '1 day')
                            GROUP BY shop_id HAVING count(*) >= :minQuestions
                        ), gone AS (
                            DELETE FROM shop_response_times WHERE shop_id NOT IN (SELECT shop_id FROM counted)
                        )
                        INSERT INTO shop_response_times (shop_id, answered_percent, typical_minutes)
                        SELECT shop_id, answered, minutes FROM counted
                        ON CONFLICT (shop_id) DO UPDATE SET answered_percent = excluded.answered_percent,
                            typical_minutes = excluded.typical_minutes
                        """)
                .param("since", JdbcTimestamps.toUtc(since))
                .param("now", JdbcTimestamps.toUtc(now))
                .param("minQuestions", minQuestions)
                .update();
    }

    private static AutoReply mapReply(ResultSet rs, int rowNum) throws SQLException {
        return new AutoReply(
                rs.getString("text"),
                Arrays.stream((Short[]) rs.getArray("open_days").getArray())
                        .map(day -> DayOfWeek.of(day))
                        .collect(Collectors.toSet()),
                rs.getObject("opens_at", LocalTime.class),
                rs.getObject("closes_at", LocalTime.class));
    }
}
