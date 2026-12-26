package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ChatReportRepository;
import com.apirat.shop.catalog.domain.model.ChatReport;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcChatReportRepository implements ChatReportRepository {

    private static final String SELECT_OPEN = """
            SELECT r.id, r.conversation_id, s.name AS shop_name, c.customer_name, r.by_shop, r.reason,
                   r.until_message_id, r.created_at
            FROM chat_reports r
            JOIN conversations c ON c.id = r.conversation_id
            JOIN shops s ON s.id = c.shop_id
            WHERE r.status = 'OPEN'
            """;

    private final JdbcClient jdbcClient;

    public JdbcChatReportRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean add(UUID conversationId, boolean byShop, String reason, Instant now) {
        return jdbcClient
                        .sql("""
                        INSERT INTO chat_reports (id, conversation_id, by_shop, reason, until_message_id, created_at)
                        SELECT :id, :conversationId, :byShop, :reason, max(m.id), :now
                        FROM chat_messages m WHERE m.conversation_id = :conversationId
                        ON CONFLICT (conversation_id, by_shop) WHERE status = 'OPEN' DO NOTHING
                        """)
                        .param("id", UUID.randomUUID())
                        .param("conversationId", conversationId)
                        .param("byShop", byShop)
                        .param("reason", reason)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .update()
                == 1;
    }

    @Override
    public boolean isReported(UUID conversationId, boolean byShop) {
        return jdbcClient
                .sql("""
                        SELECT EXISTS (SELECT 1 FROM chat_reports
                                       WHERE conversation_id = :id AND by_shop = :byShop AND status = 'OPEN')
                        """)
                .param("id", conversationId)
                .param("byShop", byShop)
                .query(Boolean.class)
                .single();
    }

    @Override
    public Optional<ChatReport> find(UUID id) {
        return jdbcClient
                .sql(SELECT_OPEN + " AND r.id = :id")
                .param("id", id)
                .query(JdbcChatReportRepository::mapRow)
                .optional();
    }

    @Override
    public ReportPage findAll(int page, int size) {
        long total = jdbcClient
                .sql("SELECT count(*) FROM chat_reports WHERE status = 'OPEN'")
                .query(Long.class)
                .single();
        return new ReportPage(
                jdbcClient
                        .sql(SELECT_OPEN + " ORDER BY r.created_at, r.id LIMIT :limit OFFSET :offset")
                        .param("limit", size)
                        .param("offset", (long) page * size)
                        .query(JdbcChatReportRepository::mapRow)
                        .list(),
                page,
                size,
                total);
    }

    @Override
    public boolean dismiss(UUID id, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE chat_reports SET status = 'DISMISSED', decided_at = :now
                        WHERE id = :id AND status = 'OPEN'
                        """)
                        .param("id", id)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .update()
                == 1;
    }

    @Override
    public boolean closeChat(UUID conversationId, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE chat_reports SET status = 'CLOSED_CHAT', decided_at = :now
                        WHERE conversation_id = :id AND status = 'OPEN'
                        """)
                        .param("id", conversationId)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .update()
                > 0;
    }

    private static ChatReport mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new ChatReport(
                rs.getObject("id", UUID.class),
                rs.getObject("conversation_id", UUID.class),
                rs.getString("shop_name"),
                rs.getString("customer_name"),
                rs.getBoolean("by_shop"),
                rs.getString("reason"),
                rs.getLong("until_message_id"),
                JdbcTimestamps.instant(rs, "created_at"));
    }
}
