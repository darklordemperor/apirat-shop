package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.AutoReplyRepository;
import com.apirat.shop.catalog.application.port.ChatReportRepository;
import com.apirat.shop.catalog.application.port.ConversationRepository;
import com.apirat.shop.catalog.application.port.ConversationRepository.NewMessage;
import com.apirat.shop.catalog.application.port.ConversationRepository.SummaryPage;
import com.apirat.shop.catalog.application.port.PictureStorage;
import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.ChatMessage;
import com.apirat.shop.catalog.domain.model.Conversation;
import com.apirat.shop.catalog.domain.model.Holiday;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.Shop;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import com.apirat.shop.contracts.events.ChatChangedEvent;
import com.apirat.shop.contracts.events.ChatMessageSentEvent;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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
    /** After an answer of the shop, or an automatic one, before the next automatic one. */
    private static final Duration QUIET = Duration.ofHours(6);

    private final ConversationRepository conversations;
    private final ChatReportRepository reports;
    private final AutoReplyRepository autoReplies;
    private final ShopRepository shops;
    private final ProductRepository products;
    private final ManageSellerCatalogUseCase sellerCatalog;
    private final PictureStorage storage;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ChatUseCase(
            ConversationRepository conversations,
            ChatReportRepository reports,
            AutoReplyRepository autoReplies,
            ShopRepository shops,
            ProductRepository products,
            ManageSellerCatalogUseCase sellerCatalog,
            PictureStorage storage,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        this.conversations = conversations;
        this.reports = reports;
        this.autoReplies = autoReplies;
        this.shops = shops;
        this.products = products;
        this.sellerCatalog = sellerCatalog;
        this.storage = storage;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * {@code name} is the one of the other side, who has read the messages up to {@code otherReadId}. {@code open} is
     * false when no more can be written, {@code closedByAdmin} when that is why. {@code reported} is true while an admin
     * has not decided about a report of this side.
     */
    public record Thread(
            String name,
            boolean open,
            boolean closedByAdmin,
            boolean reported,
            long otherReadId,
            List<ChatMessage> messages) {}

    /** Which messages to read: those after one, those before one, or with neither the newest. */
    public record Range(Long before, Long after) {}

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
        return conversations
                .find(shopId, customerSub)
                .map(conversation -> thread(shop.name(), shop, conversation, false, range))
                .orElseGet(() -> new Thread(shop.name(), !shop.sellerBlocked(), false, false, 0, List.of()));
    }

    public Thread readAsShop(String sellerSub, UUID conversationId, Range range) {
        Shop shop = sellerCatalog.getShop(sellerSub);
        Conversation conversation = requireOwn(shop, conversations.findById(conversationId));
        return thread(conversation.customerName(), shop, conversation, true, range);
    }

    private Thread thread(String name, Shop shop, Conversation conversation, boolean toShop, Range range) {
        return new Thread(
                name,
                !shop.sellerBlocked() && !conversation.closed(),
                conversation.closed(),
                reports.isReported(conversation.id(), toShop),
                toShop ? conversation.customerReadId() : conversation.shopReadId(),
                read(conversation.id(), range));
    }

    /** Everybody who works for the shop may see it. */
    Conversation requireOfShop(String sellerSub, UUID conversationId) {
        return requireOwn(sellerCatalog.getShop(sellerSub), conversations.findById(conversationId));
    }

    /** {@code productId} is what the customer was looking at, or null. */
    public void writeAsCustomer(String customerSub, String customerName, UUID shopId, String text, UUID productId) {
        sendAsCustomer(customerSub, customerName, shopId, new NewMessage(text, null, productId));
    }

    public void sendPictureAsCustomer(String customerSub, String customerName, UUID shopId, byte[] content) {
        PictureFile file = PictureFile.check(content);
        requireWritable(customerSub, shopId);
        conversations.find(shopId, customerSub).ifPresent(conversation -> checkCanWrite(conversation, false));
        StoredPicture picture = storage.save(file, false);
        sendAsCustomer(customerSub, customerName, shopId, new NewMessage("", picture.id(), null));
    }

    public void writeAsShop(String sellerSub, UUID conversationId, String text) {
        sendAsShop(sellerSub, conversationId, new NewMessage(text, null, null));
    }

    public void sendPictureAsShop(String sellerSub, UUID conversationId, byte[] content) {
        PictureFile file = PictureFile.check(content);
        checkCanWrite(
                requireOwn(sellerCatalog.requireActiveShop(sellerSub), conversations.findById(conversationId)), true);
        StoredPicture picture = storage.save(file, false);
        sendAsShop(sellerSub, conversationId, new NewMessage("", picture.id(), null));
    }

    public PictureFile pictureForCustomer(String customerSub, UUID shopId, UUID pictureId) {
        return picture(conversations.find(shopId, customerSub), pictureId);
    }

    public PictureFile pictureForShop(String sellerSub, UUID conversationId, UUID pictureId) {
        return picture(Optional.of(requireOfShop(sellerSub, conversationId)), pictureId);
    }

    public void markReadByCustomer(String customerSub, UUID shopId, long until) {
        conversations
                .find(shopId, customerSub)
                .ifPresent(conversation -> markRead(conversation, requireShop(shopId), false, until));
    }

    public void markReadByShop(String sellerSub, UUID conversationId, long until) {
        Shop shop = sellerCatalog.getShop(sellerSub);
        markRead(requireOwn(shop, conversations.findById(conversationId)), shop, true, until);
    }

    private void sendAsCustomer(String customerSub, String customerName, UUID shopId, NewMessage message) {
        transactions.inTransaction(() -> {
            Shop shop = requireWritable(customerSub, shopId);
            UUID productId = message.productId();
            if (productId != null
                    && products.findById(productId)
                            .filter(product -> product.shopId().equals(shopId))
                            .isEmpty()) {
                throw new ResourceNotFoundException("Product not found");
            }
            Instant now = Instant.now(clock);
            Conversation conversation = conversations.openAndLock(shopId, customerSub, customerName, now);
            send(conversation, shop, false, message, now);
            boolean onHoliday = shop.holiday() != null && shop.holiday().isOn(LocalDate.ofInstant(now, Holiday.ZONE));
            autoReplies
                    .find(shopId)
                    .filter(reply -> onHoliday || !reply.isOpen(now))
                    .ifPresent(reply ->
                            conversations.addAutomatic(conversation.id(), reply.text(), now, now.minus(QUIET)));
            return null;
        });
    }

    private void sendAsShop(String sellerSub, UUID conversationId, NewMessage message) {
        transactions.inTransaction(() -> {
            Shop shop = sellerCatalog.requireActiveShop(sellerSub);
            send(requireOwn(shop, conversations.lock(conversationId)), shop, true, message, Instant.now(clock));
            return null;
        });
    }

    private void send(Conversation conversation, Shop shop, boolean fromShop, NewMessage message, Instant now) {
        long unread = checkCanWrite(conversation, fromShop);
        conversations.add(conversation.id(), fromShop, message, now);
        tellOpenPages(conversation, shop, now);
        if (unread == 0) {
            outbox.append(
                    ChatMessageSentEvent.TOPIC,
                    "conversation",
                    conversation.id().toString(),
                    now,
                    new ChatMessageSentEvent(
                            fromShop ? conversation.customerKeycloakSub() : shop.ownerKeycloakSub(),
                            fromShop,
                            shop.id(),
                            shop.name(),
                            now));
        }
    }

    private void markRead(Conversation conversation, Shop shop, boolean byShop, long until) {
        transactions.inTransaction(() -> {
            if (conversations.markRead(conversation.id(), byShop, until)) {
                tellOpenPages(conversation, shop, Instant.now(clock));
            }
            return null;
        });
    }

    void tellOpenPages(Conversation conversation, Instant now) {
        tellOpenPages(conversation, requireShop(conversation.shopId()), now);
    }

    private void tellOpenPages(Conversation conversation, Shop shop, Instant now) {
        outbox.append(
                ChatChangedEvent.TOPIC,
                "conversation",
                conversation.id().toString(),
                now,
                new ChatChangedEvent(
                        conversation.customerKeycloakSub(), shop.ownerKeycloakSub(), shop.id(), conversation.id()));
    }

    /** Returns how many messages the other side has not read. */
    private long checkCanWrite(Conversation conversation, boolean fromShop) {
        if (conversation.closed()) {
            throw new BusinessConflictException("chat-closed", "An admin closed the conversation");
        }
        long unread = conversations.countUnread(conversation, fromShop);
        if (unread >= MAX_UNREAD) {
            throw new BusinessConflictException("chat-unread", "The other side has to read first");
        }
        return unread;
    }

    private PictureFile picture(Optional<Conversation> conversation, UUID pictureId) {
        return conversation
                .filter(found -> conversations.hasPicture(found.id(), pictureId, Long.MAX_VALUE))
                .flatMap(found -> storage.read(pictureId, false))
                .orElseThrow(() -> new ResourceNotFoundException("Picture not found"));
    }

    private Shop requireWritable(String customerSub, UUID shopId) {
        Shop shop = requireShop(shopId);
        if (shop.sellerBlocked()) {
            throw new BusinessConflictException("shop-closed", "The shop is closed");
        }
        if (shop.ownerKeycloakSub().equals(customerSub)) {
            throw new BusinessConflictException("own-shop", "This is your own shop");
        }
        return shop;
    }

    private List<ChatMessage> read(UUID conversationId, Range range) {
        return range.after() != null
                ? conversations.findAfter(conversationId, range.after(), MESSAGES_AT_ONCE)
                : conversations.findBefore(
                        conversationId, range.before() == null ? Long.MAX_VALUE : range.before(), MESSAGES_AT_ONCE);
    }

    private Shop requireShop(UUID shopId) {
        return shops.findById(shopId).orElseThrow(() -> new ResourceNotFoundException("Shop not found"));
    }

    private static Conversation requireOwn(Shop shop, Optional<Conversation> found) {
        return found.filter(conversation -> conversation.shopId().equals(shop.id()))
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found"));
    }
}
