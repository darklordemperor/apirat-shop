package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.ChatMessageSentEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.ProductNewsEvent;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.NotificationRepository;
import com.apirat.shop.user.application.port.NotificationRepository.NotificationPage;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.model.Notification;
import com.apirat.shop.user.domain.model.NotificationKind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** News about orders and products inside the app. Nobody is told about what they did themselves. */
public class NotificationUseCase {

    private static final Duration KEEP = Duration.ofDays(90);

    private final NotificationRepository notifications;
    private final UserAccountRepository users;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public NotificationUseCase(
            NotificationRepository notifications,
            UserAccountRepository users,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.notifications = notifications;
        this.users = users;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    public NotificationPage list(String keycloakSub, int page, int size) {
        return notifications.find(keycloakSub, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public long countUnread(String keycloakSub) {
        return notifications.countUnread(keycloakSub);
    }

    public void markRead(String keycloakSub, Instant createdUntil) {
        notifications.markRead(keycloakSub, createdUntil, Instant.now(clock));
    }

    public int deleteOld() {
        return notifications.deleteCreatedBefore(Instant.now(clock).minus(KEEP));
    }

    public void onOrderChanged(UUID eventId, OrderChangedEvent event) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, OrderChangedEvent.TOPIC, Instant.now(clock))) {
                forCustomer(event).forEach(kind -> notifyOf(event, event.customerKeycloakSub(), kind));
                forSeller(event).forEach(kind -> notifyOf(event, event.sellerKeycloakSub(), kind));
                if (event.change() == OrderChangedEvent.Change.RETURN_REFUSED) {
                    users.findAdmins().forEach(admin ->
                            notifyOf(event, admin, NotificationKind.ADMIN_RETURN_DISPUTED));
                }
            }
            return null;
        });
    }

    public void onProductNews(UUID eventId, ProductNewsEvent event) {
        NotificationKind kind = switch (event.kind()) {
            case REVIEWED -> NotificationKind.PRODUCT_REVIEWED;
            case REVIEW_REPLIED -> NotificationKind.REVIEW_REPLIED;
            case BACK_IN_STOCK -> NotificationKind.WISH_BACK_IN_STOCK;
            case PRICE_DROPPED -> NotificationKind.WISH_PRICE_DROPPED;
        };
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, ProductNewsEvent.TOPIC, Instant.now(clock))) {
                event.recipientKeycloakSubs().forEach(recipient -> notifications.insert(new Notification(
                        UUID.randomUUID(), recipient, kind, null, event.shopName(), event.productName(), 0,
                        event.productSlug(), event.lowestPrice(), event.happenedAt(), false)));
            }
            return null;
        });
    }

    public void onChatMessageSent(UUID eventId, ChatMessageSentEvent event) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, ChatMessageSentEvent.TOPIC, Instant.now(clock))) {
                notifications.insert(Notification.aboutShop(
                        event.recipientKeycloakSub(),
                        event.fromShop() ? NotificationKind.CHAT_FROM_SHOP : NotificationKind.CHAT_FROM_CUSTOMER,
                        event.shopName(),
                        event.sentAt()));
            }
            return null;
        });
    }

    private static List<NotificationKind> forCustomer(OrderChangedEvent event) {
        return switch (event.change()) {
            case SHIPPED -> List.of(NotificationKind.ORDER_SHIPPED);
            case REFUNDED -> List.of(NotificationKind.ORDER_REFUNDED);
            case RETURN_REFUSED -> List.of(NotificationKind.ORDER_RETURN_REFUSED);
            case RETURNED -> List.of(NotificationKind.ORDER_RETURN_ACCEPTED);
            case COMPLETED -> switch (event.reason()) {
                case null -> List.of();
                case RETURN_REJECTED_BY_ADMIN -> List.of(NotificationKind.ORDER_RETURN_REJECTED);
                default -> List.of(NotificationKind.ORDER_AUTO_COMPLETED);
            };
            case CANCELLED -> switch (event.reason()) {
                case NOT_SHIPPED -> List.of(NotificationKind.ORDER_NOT_SHIPPED);
                case SELLER_BLOCKED -> List.of(NotificationKind.ORDER_SELLER_BLOCKED);
                case null, default -> List.of();
            };
            case PAID, RETURN_REQUESTED -> List.of();
        };
    }

    private static List<NotificationKind> forSeller(OrderChangedEvent event) {
        return switch (event.change()) {
            case PAID -> List.of(NotificationKind.SALE_NEW);
            case COMPLETED -> List.of(NotificationKind.SALE_COMPLETED);
            case CANCELLED -> List.of(event.reason() == OrderChangedEvent.Reason.NOT_SHIPPED
                    ? NotificationKind.SALE_NOT_SHIPPED
                    : NotificationKind.SALE_CANCELLED);
            case RETURN_REQUESTED -> List.of(NotificationKind.SALE_RETURN_REQUESTED);
            case RETURNED -> event.reason() == null ? List.of() : List.of(NotificationKind.SALE_RETURNED);
            case SHIPPED, RETURN_REFUSED, REFUNDED -> List.of();
        };
    }

    private void notifyOf(OrderChangedEvent event, String recipient, NotificationKind kind) {
        notifications.insert(new Notification(
                UUID.randomUUID(),
                recipient,
                kind,
                event.orderId(),
                event.shopName(),
                event.items().getFirst().productName(),
                event.items().size() - 1,
                null,
                null,
                event.changedAt(),
                false));
    }
}
