package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ConversationRepository;
import com.apirat.shop.catalog.application.port.ConversationRepository.SummaryPage;
import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.ChatMessage;
import com.apirat.shop.catalog.domain.model.Conversation;
import com.apirat.shop.catalog.domain.model.Shop;
import com.apirat.shop.contracts.events.ChatMessageSentEvent;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Customers and shops write to each other. The customer always starts; for the customer a conversation is the one with a
 * certain shop, for the shop it has an id.
 */
public class ChatUseCase {

    private static final int MESSAGES_AT_ONCE = 50;
    /** Nobody can fill the screen of somebody who does not answer. */
    private static final int MAX_UNREAD = 30;

    private final ConversationRepository conversations;
    private final ShopRepository shops;
    private final ProductRepository products;
    private final ManageSellerCatalogUseCase sellerCatalog;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ChatUseCase(
            ConversationRepository conversations,
            ShopRepository shops,
            ProductRepository products,
            ManageSellerCatalogUseCase sellerCatalog,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.conversations = conversations;
        this.shops = shops;
        this.products = products;
        this.sellerCatalog = sellerCatalog;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * {@code name} is the one of the other side, who has read the messages up to {@code otherReadId}. {@code open} is
     * false when no more can be written.
     */
    public record Thread(String name, boolean open, long otherReadId, List<ChatMessage> messages) {
    }

    /** Which messages to read: those after one, those before one, or with neither the newest. */
    public record Range(Long before, Long after) {
    }

    public SummaryPage listOfCustomer(String customerSub, int page, int size) {
        return conversations.findByCustomer(customerSub, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public SummaryPage listOfShop(String sellerSub, int page, int size) {
        return conversations.findByShop(
                sellerCatalog.getShop(sellerSub).id(), Math.max(0, page), Math.clamp(size, 1, 50));
    }

    /** Empty when the customer has not written to the shop yet. */
    public Thread readAsCustomer(String customerSub, UUID shopId, Range range) {
        Shop shop = requireShop(shopId);
        return conversations.find(shopId, customerSub)
                .map(conversation -> new Thread(
                        shop.name(), !shop.sellerBlocked(), conversation.shopReadId(), read(conversation.id(), range)))
                .orElseGet(() -> new Thread(shop.name(), !shop.sellerBlocked(), 0, List.of()));
    }

    public Thread readAsShop(String sellerSub, UUID conversationId, Range range) {
        Shop shop = sellerCatalog.getShop(sellerSub);
        Conversation conversation = requireOwn(shop, conversations.findById(conversationId));
        return new Thread(conversation.customerName(), !shop.sellerBlocked(), conversation.customerReadId(),
                read(conversationId, range));
    }

    /** {@code productId} is what the customer was looking at, or null. */
    public void writeAsCustomer(String customerSub, String customerName, UUID shopId, String text, UUID productId) {
        transactions.inTransaction(() -> {
            Shop shop = requireShop(shopId);
            if (shop.sellerBlocked()) {
                throw new BusinessConflictException("shop-closed", "The shop is closed");
            }
            if (shop.ownerKeycloakSub().equals(customerSub)) {
                throw new BusinessConflictException("own-shop", "This is your own shop");
            }
            if (productId != null
                    && products.findById(productId).filter(product -> product.shopId().equals(shopId)).isEmpty()) {
                throw new ResourceNotFoundException("Product not found");
            }
            Instant now = Instant.now(clock);
            Conversation conversation = conversations.openAndLock(shopId, customerSub, customerName, now);
            write(conversation, shop, false, text, productId, now);
            return null;
        });
    }

    public void writeAsShop(String sellerSub, UUID conversationId, String text) {
        transactions.inTransaction(() -> {
            Shop shop = sellerCatalog.requireActiveShop(sellerSub);
            write(requireOwn(shop, conversations.lock(conversationId)), shop, true, text, null, Instant.now(clock));
            return null;
        });
    }

    public void markReadByCustomer(String customerSub, UUID shopId, long until) {
        conversations.find(shopId, customerSub)
                .ifPresent(conversation -> conversations.markRead(conversation.id(), false, until));
    }

    public void markReadByShop(String sellerSub, UUID conversationId, long until) {
        requireOwn(sellerCatalog.getShop(sellerSub), conversations.findById(conversationId));
        conversations.markRead(conversationId, true, until);
    }

    private void write(
            Conversation conversation, Shop shop, boolean fromShop, String text, UUID productId, Instant now) {
        long unread = conversations.countUnread(conversation, fromShop);
        if (unread >= MAX_UNREAD) {
            throw new BusinessConflictException("chat-unread", "The other side has to read first");
        }
        conversations.add(conversation.id(), fromShop, text, productId, now);
        if (unread == 0) {
            outbox.append(ChatMessageSentEvent.TOPIC, "conversation", conversation.id().toString(), now,
                    new ChatMessageSentEvent(
                            fromShop ? conversation.customerKeycloakSub() : shop.ownerKeycloakSub(),
                            fromShop, shop.id(), shop.name(), now));
        }
    }

    private List<ChatMessage> read(UUID conversationId, Range range) {
        return range.after() != null
                ? conversations.findAfter(conversationId, range.after(), MESSAGES_AT_ONCE)
                : conversations.findBefore(conversationId,
                        range.before() == null ? Long.MAX_VALUE : range.before(), MESSAGES_AT_ONCE);
    }

    private Shop requireShop(UUID shopId) {
        return shops.findById(shopId).orElseThrow(() -> new ResourceNotFoundException("Shop not found"));
    }

    private static Conversation requireOwn(Shop shop, Optional<Conversation> found) {
        return found
                .filter(conversation -> conversation.shopId().equals(shop.id()))
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found"));
    }
}
