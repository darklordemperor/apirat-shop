package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.ChatMessage;
import com.apirat.shop.catalog.domain.model.Conversation;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationRepository {

    Optional<Conversation> find(UUID shopId, String customerKeycloakSub);

    Optional<Conversation> findById(UUID id);

    /** Holds back further messages of the conversation until the current transaction ends. */
    Optional<Conversation> lock(UUID id);

    /** Like {@link #lock}, and starts the conversation if there is none. */
    Conversation openAndLock(UUID shopId, String customerKeycloakSub, String customerName, Instant now);

    /** Whoever writes has read everything before. {@code productId} may be null. */
    void add(UUID conversationId, boolean fromShop, String text, UUID productId, Instant now);

    /** How many messages of one side the other has not read. */
    long countUnread(Conversation conversation, boolean fromShop);

    /** Those after the message with the id {@code after}, oldest first. */
    List<ChatMessage> findAfter(UUID conversationId, long after, int limit);

    /** The newest ones before the message with the id {@code before}, oldest first. */
    List<ChatMessage> findBefore(UUID conversationId, long before, int limit);

    void markRead(UUID conversationId, boolean byShop, long until);

    SummaryPage findByCustomer(String customerKeycloakSub, int page, int size);

    SummaryPage findByShop(UUID shopId, int page, int size);

    /** {@code name} is the one of the other side. */
    record Summary(
            UUID id, UUID shopId, String name, String lastText, boolean lastFromShop, Instant lastMessageAt, long unread) {
    }

    record SummaryPage(List<Summary> items, int page, int size, long totalItems) {
    }
}
