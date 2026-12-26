package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ConversationRepository;
import com.apirat.shop.catalog.domain.model.ChatMessage;
import com.apirat.shop.catalog.domain.model.Conversation;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcConversationRepository implements ConversationRepository {

    private static final String COLUMNS =
            "id, shop_id, customer_keycloak_sub, customer_name, customer_read_id, shop_read_id, "
                    + "closed_at IS NOT NULL AS closed";
    private static final String SELECT_MESSAGES = """
            SELECT m.id, m.from_shop, m.text, p.name AS product_name, p.slug AS product_slug,
                   m.picture_id, m.automatic, m.sent_at
            FROM chat_messages m
            LEFT JOIN products p ON p.id = m.product_id AND p.deleted_at IS NULL
            WHERE m.conversation_id = :id
            """;

    private final JdbcClient jdbcClient;
    private final UnusedPictures files;

    public JdbcConversationRepository(JdbcClient jdbcClient, UnusedPictures files) {
        this.jdbcClient = jdbcClient;
        this.files = files;
    }

    @Override
    public Optional<Conversation> find(UUID shopId, String customerKeycloakSub) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + """
                         FROM conversations WHERE shop_id = :shopId AND customer_keycloak_sub = :sub
                        """)
                .param("shopId", shopId)
                .param("sub", customerKeycloakSub)
                .query(Conversation.class)
                .optional();
    }

    @Override
    public Optional<Conversation> findById(UUID id) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + " FROM conversations WHERE id = :id")
                .param("id", id)
                .query(Conversation.class)
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Conversation> lock(UUID id) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + " FROM conversations WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query(Conversation.class)
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Conversation openAndLock(UUID shopId, String customerKeycloakSub, String customerName, Instant now) {
        return jdbcClient
                .sql("""
                        INSERT INTO conversations (id, shop_id, customer_keycloak_sub, customer_name, last_message_at)
                        VALUES (:id, :shopId, :sub, :name, :now)
                        ON CONFLICT (customer_keycloak_sub, shop_id) DO UPDATE SET customer_name = excluded.customer_name
                        RETURNING
                        """ + " " + COLUMNS)
                .param("id", UUID.randomUUID())
                .param("shopId", shopId)
                .param("sub", customerKeycloakSub)
                .param("name", customerName)
                .param("now", JdbcTimestamps.toUtc(now))
                .query(Conversation.class)
                .single();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(UUID conversationId, boolean fromShop, NewMessage message, Instant now) {
        if (message.pictureId() != null) {
            files.use(message.pictureId());
        }
        long id = jdbcClient
                .sql("""
                        INSERT INTO chat_messages (conversation_id, from_shop, text, product_id, picture_id, sent_at)
                        VALUES (:conversationId, :fromShop, :text, :productId, :pictureId, :now)
                        RETURNING id
                        """)
                .param("conversationId", conversationId)
                .param("fromShop", fromShop)
                .param("text", message.text())
                .param("productId", message.productId())
                .param("pictureId", message.pictureId())
                .param("now", JdbcTimestamps.toUtc(now))
                .query(Long.class)
                .single();
        jdbcClient
                .sql("UPDATE conversations SET last_message_at = :now WHERE id = :id")
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", conversationId)
                .update();
        markRead(conversationId, fromShop, id);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void addAutomatic(UUID conversationId, String text, Instant now, Instant since) {
        jdbcClient
                .sql("""
                        INSERT INTO chat_messages (conversation_id, from_shop, text, automatic, sent_at)
                        SELECT :conversationId, TRUE, :text, TRUE, :now
                        WHERE NOT EXISTS (
                            SELECT 1 FROM chat_messages
                            WHERE conversation_id = :conversationId AND from_shop AND sent_at > :since)
                        """)
                .param("conversationId", conversationId)
                .param("text", text)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("since", JdbcTimestamps.toUtc(since))
                .update();
    }

    @Override
    public long countUnread(Conversation conversation, boolean fromShop) {
        return jdbcClient
                .sql("""
                        SELECT count(*) FROM chat_messages
                        WHERE conversation_id = :id AND from_shop = :fromShop AND id > :readId AND NOT automatic
                        """)
                .param("id", conversation.id())
                .param("fromShop", fromShop)
                .param("readId", fromShop ? conversation.customerReadId() : conversation.shopReadId())
                .query(Long.class)
                .single();
    }

    @Override
    public List<ChatMessage> findAfter(UUID conversationId, long after, int limit) {
        return jdbcClient
                .sql(SELECT_MESSAGES + " AND m.id > :after ORDER BY m.id LIMIT :limit")
                .param("id", conversationId)
                .param("after", after)
                .param("limit", limit)
                .query(JdbcConversationRepository::mapMessage)
                .list();
    }

    @Override
    public List<ChatMessage> findBefore(UUID conversationId, long before, int limit) {
        return jdbcClient
                .sql(SELECT_MESSAGES + " AND m.id < :before ORDER BY m.id DESC LIMIT :limit")
                .param("id", conversationId)
                .param("before", before)
                .param("limit", limit)
                .query(JdbcConversationRepository::mapMessage)
                .list()
                .reversed();
    }

    @Override
    public boolean hasPicture(UUID conversationId, UUID pictureId, long until) {
        return jdbcClient
                .sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM chat_messages
                            WHERE conversation_id = :id AND picture_id = :pictureId AND id <= :until)
                        """)
                .param("id", conversationId)
                .param("pictureId", pictureId)
                .param("until", until)
                .query(Boolean.class)
                .single();
    }

    @Override
    public void close(UUID id, Instant now) {
        jdbcClient
                .sql("UPDATE conversations SET closed_at = :now WHERE id = :id")
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .update();
    }

    @Override
    public boolean markRead(UUID conversationId, boolean byShop, long until) {
        String column = byShop ? "shop_read_id" : "customer_read_id";
        // Never past the newest message: what is not written yet cannot be read
        return jdbcClient
                        .sql("""
                        UPDATE conversations c SET %1$s = newest.id
                        FROM (SELECT least(:until, max(id)) AS id FROM chat_messages WHERE conversation_id = :id) newest
                        WHERE c.id = :id AND c.%1$s < newest.id
                        """.formatted(column))
                        .param("until", until)
                        .param("id", conversationId)
                        .update()
                == 1;
    }

    @Override
    public SummaryPage findByCustomer(String customerKeycloakSub, int page, int size) {
        return findPage(
                "c.customer_keycloak_sub = :owner",
                "s.name",
                "m.from_shop AND m.id > c.customer_read_id",
                customerKeycloakSub,
                page,
                size);
    }

    @Override
    public SummaryPage findByShop(UUID shopId, int page, int size) {
        return findPage(
                "c.shop_id = :owner",
                "c.customer_name",
                "NOT m.from_shop AND m.id > c.shop_read_id",
                shopId,
                page,
                size);
    }

    private SummaryPage findPage(String mine, String name, String unread, Object owner, int page, int size) {
        long total = jdbcClient
                .sql("SELECT count(*) FROM conversations c WHERE " + mine)
                .param("owner", owner)
                .query(Long.class)
                .single();
        return new SummaryPage(
                jdbcClient
                        .sql("""
                        SELECT c.id, c.shop_id, %s AS name, last.text AS last_text, last.from_shop AS last_from_shop,
                               c.last_message_at,
                               (SELECT count(*) FROM chat_messages m WHERE m.conversation_id = c.id AND %s) AS unread
                        FROM conversations c
                        JOIN shops s ON s.id = c.shop_id
                        CROSS JOIN LATERAL (
                            SELECT text, from_shop FROM chat_messages
                            WHERE conversation_id = c.id ORDER BY id DESC LIMIT 1
                        ) last
                        WHERE %s
                        ORDER BY c.last_message_at DESC, c.id
                        LIMIT :limit OFFSET :offset
                        """.formatted(name, unread, mine))
                        .param("owner", owner)
                        .param("limit", size)
                        .param("offset", (long) page * size)
                        .query(JdbcConversationRepository::mapSummary)
                        .list(),
                page,
                size,
                total);
    }

    private static Summary mapSummary(ResultSet rs, int rowNum) throws SQLException {
        return new Summary(
                rs.getObject("id", UUID.class),
                rs.getObject("shop_id", UUID.class),
                rs.getString("name"),
                rs.getString("last_text"),
                rs.getBoolean("last_from_shop"),
                JdbcTimestamps.instant(rs, "last_message_at"),
                rs.getLong("unread"));
    }

    private static ChatMessage mapMessage(ResultSet rs, int rowNum) throws SQLException {
        return new ChatMessage(
                rs.getLong("id"),
                rs.getBoolean("from_shop"),
                rs.getString("text"),
                rs.getString("product_name"),
                rs.getString("product_slug"),
                rs.getObject("picture_id", UUID.class),
                rs.getBoolean("automatic"),
                JdbcTimestamps.instant(rs, "sent_at"));
    }
}
