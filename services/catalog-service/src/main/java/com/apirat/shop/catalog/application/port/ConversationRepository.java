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

    /** Whoever writes has read everything before. */
    void add(UUID conversationId, boolean fromShop, NewMessage message, Instant now);

    /**
     * An answer of the shop that nobody wrote, so nobody there has read what came before. Adds nothing when the shop
     * wrote or answered like this after {@code since}.
     */
    void addAutomatic(UUID conversationId, String text, Instant now, Instant since);

    /** Among the messages up to the one with the id {@code until}. */
    boolean hasPicture(UUID conversationId, UUID pictureId, long until);

    /** Nobody can write in it any more. */
    void close(UUID id, Instant now);

    /** How many messages of one side the other has not read, without automatic answers. */
    long countUnread(Conversation conversation, boolean fromShop);

    /** Those after the message with the id {@code after}, oldest first. */
    List<ChatMessage> findAfter(UUID conversationId, long after, int limit);

    /** The newest ones before the message with the id {@code before}, oldest first. */
    List<ChatMessage> findBefore(UUID conversationId, long before, int limit);

    /** Returns false when that much was read already. */
    boolean markRead(UUID conversationId, boolean byShop, long until);

    SummaryPage findByCustomer(String customerKeycloakSub, int page, int size);

    SummaryPage findByShop(UUID shopId, int page, int size);

    /** The text is empty for a picture. {@code productId} is what the customer was looking at, or null. */
    record NewMessage(String text, UUID pictureId, UUID productId) {}

    /** {@code name} is the one of the other side; the last text is empty for a picture. */
    record Summary(
            UUID id,
            UUID shopId,
            String name,
            String lastText,
            boolean lastFromShop,
            Instant lastMessageAt,
            long unread) {}

    record SummaryPage(List<Summary> items, int page, int size, long totalItems) {}
}
