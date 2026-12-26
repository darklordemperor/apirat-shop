package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.ChatMessageSentEvent;
import com.apirat.shop.contracts.events.CouponExpiringEvent;
import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.ProductNewsEvent;
import com.apirat.shop.contracts.security.ShopPermission;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.NotificationRepository;
import com.apirat.shop.user.application.port.NotificationRepository.NotificationPage;
import com.apirat.shop.user.application.port.ShopStaffRepository;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.model.Notification;
import com.apirat.shop.user.domain.model.NotificationKind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** News about orders and products inside the app. Nobody is told about what they did themselves. */
public class NotificationUseCase {

    private static final Duration KEEP = Duration.ofDays(90);

    private final NotificationRepository notifications;
    private final UserAccountRepository users;
    private final ShopStaffRepository staff;
    private final OrderEmailUseCase emails;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public NotificationUseCase(
            NotificationRepository notifications,
            UserAccountRepository users,
            ShopStaffRepository staff,
            OrderEmailUseCase emails,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock) {
        this.notifications = notifications;
        this.users = users;
        this.staff = staff;
        this.emails = emails;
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
                emails.onOrderChanged(event);
                forCustomer(event).forEach(kind -> notifyOf(event, event.customerKeycloakSub(), kind));
                List<String> shop = forSeller(event).isEmpty()
                        ? List.of()
                        : ownerAndStaff(event.sellerKeycloakSub(), ShopPermission.ORDERS);
                forSeller(event).forEach(kind -> shop.forEach(recipient -> notifyOf(event, recipient, kind)));
                if (event.change() == OrderChangedEvent.Change.RETURN_REFUSED) {
                    users.findAdmins().forEach(admin -> notifyOf(event, admin, NotificationKind.ADMIN_RETURN_DISPUTED));
                }
            }
            return null;
        });
    }

    public void onExchangeChanged(UUID eventId, ExchangeChangedEvent event) {
        NotificationKind forCustomer = switch (event.status()) {
            case ACCEPTED -> NotificationKind.ORDER_EXCHANGE_ACCEPTED;
            case SHIPPED -> NotificationKind.ORDER_EXCHANGE_SHIPPED;
            case REFUSED -> NotificationKind.ORDER_EXCHANGE_REFUSED;
            case SOLD_OUT -> NotificationKind.ORDER_EXCHANGE_SOLD_OUT;
            case EXPIRED -> NotificationKind.ORDER_EXCHANGE_EXPIRED;
            case REQUESTED, WITHDRAWN -> null;
        };
        NotificationKind forSeller = switch (event.status()) {
            case REQUESTED -> NotificationKind.SALE_EXCHANGE_REQUESTED;
            case EXPIRED -> NotificationKind.SALE_EXCHANGE_EXPIRED;
            case ACCEPTED, SHIPPED, REFUSED, SOLD_OUT, WITHDRAWN -> null;
        };
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, ExchangeChangedEvent.TOPIC, Instant.now(clock))) {
                if (forCustomer != null) {
                    notifyOf(event, event.customerKeycloakSub(), forCustomer);
                }
                if (forSeller != null) {
                    ownerAndStaff(event.sellerKeycloakSub(), ShopPermission.ORDERS)
                            .forEach(recipient -> notifyOf(event, recipient, forSeller));
                }
            }
            return null;
        });
    }

    private void notifyOf(ExchangeChangedEvent event, String recipient, NotificationKind kind) {
        notifications.insert(new Notification(
                UUID.randomUUID(),
                recipient,
                kind,
                event.orderId(),
                event.shopName(),
                event.productName(),
                0,
                null,
                null,
                event.changedAt(),
                false));
    }

    public void onProductNews(UUID eventId, ProductNewsEvent event) {
        NotificationKind kind = switch (event.kind()) {
            case REVIEWED -> NotificationKind.PRODUCT_REVIEWED;
            case REVIEW_REPLIED -> NotificationKind.REVIEW_REPLIED;
            case QUESTION_ASKED -> NotificationKind.PRODUCT_QUESTION;
            case QUESTION_ANSWERED -> NotificationKind.QUESTION_ANSWERED;
            case REVIEW_REMINDER -> NotificationKind.REVIEW_REMINDER;
            case LOW_STOCK -> NotificationKind.PRODUCT_LOW_STOCK;
            case BACK_IN_STOCK -> NotificationKind.WISH_BACK_IN_STOCK;
            case PRICE_DROPPED -> NotificationKind.WISH_PRICE_DROPPED;
            case NEW_PRODUCT -> NotificationKind.FOLLOWED_NEW_PRODUCT;
            case SALE_STARTED -> NotificationKind.FOLLOWED_SALE_STARTED;
        };
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, ProductNewsEvent.TOPIC, Instant.now(clock))) {
                Stream<String> recipients = event.recipientKeycloakSubs().stream();
                ShopPermission staffWith = switch (kind) {
                    case PRODUCT_REVIEWED, PRODUCT_QUESTION -> ShopPermission.CHAT;
                    case PRODUCT_LOW_STOCK -> ShopPermission.PRODUCTS;
                    default -> null;
                };
                if (staffWith != null) {
                    recipients = recipients.flatMap(owner -> ownerAndStaff(owner, staffWith).stream());
                }
                recipients.forEach(recipient -> notifications.insert(new Notification(
                        UUID.randomUUID(),
                        recipient,
                        kind,
                        null,
                        event.shopName(),
                        event.productName(),
                        0,
                        event.productSlug(),
                        event.lowestPrice(),
                        event.happenedAt(),
                        false)));
            }
            return null;
        });
    }

    public void onCouponExpiring(UUID eventId, CouponExpiringEvent event) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, CouponExpiringEvent.TOPIC, Instant.now(clock))) {
                event.recipientKeycloakSubs()
                        .forEach(recipient -> notifications.insert(
                                Notification.aboutCoupon(recipient, event.code(), event.happenedAt())));
            }
            return null;
        });
    }

    public void onChatMessageSent(UUID eventId, ChatMessageSentEvent event) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, ChatMessageSentEvent.TOPIC, Instant.now(clock))) {
                if (event.fromShop()) {
                    notifications.insert(Notification.aboutShop(
                            event.recipientKeycloakSub(),
                            NotificationKind.CHAT_FROM_SHOP,
                            event.shopName(),
                            event.sentAt()));
                } else {
                    ownerAndStaff(event.recipientKeycloakSub(), ShopPermission.CHAT)
                            .forEach(recipient -> notifications.insert(Notification.aboutShop(
                                    recipient, NotificationKind.CHAT_FROM_CUSTOMER, event.shopName(), event.sentAt())));
                }
            }
            return null;
        });
    }

    private List<String> ownerAndStaff(String ownerSub, ShopPermission permission) {
        return Stream.concat(Stream.of(ownerSub), staff.findStaffWith(ownerSub, permission).stream())
                .toList();
    }

    private static List<NotificationKind> forCustomer(OrderChangedEvent event) {
        return switch (event.change()) {
            case SHIPPED -> List.of(NotificationKind.ORDER_SHIPPED);
            case DELIVERED -> List.of(NotificationKind.ORDER_DELIVERED);
            case REFUNDED -> List.of(NotificationKind.ORDER_REFUNDED);
            case RETURN_REFUSED -> List.of(NotificationKind.ORDER_RETURN_REFUSED);
            case RETURNED -> List.of(NotificationKind.ORDER_RETURN_ACCEPTED);
            case COMPLETED ->
                switch (event.reason()) {
                    case null -> List.of();
                    case RETURN_REJECTED_BY_ADMIN -> List.of(NotificationKind.ORDER_RETURN_REJECTED);
                    default -> List.of(NotificationKind.ORDER_AUTO_COMPLETED);
                };
            case CANCELLED ->
                switch (event.reason()) {
                    case NOT_SHIPPED -> List.of(NotificationKind.ORDER_NOT_SHIPPED);
                    case SELLER_BLOCKED -> List.of(NotificationKind.ORDER_SELLER_BLOCKED);
                    case NOT_ACCEPTED -> List.of(NotificationKind.ORDER_NOT_ACCEPTED);
                    case null, default -> List.of();
                };
            case PAID, CONFIRMED, RETURN_REQUESTED, RETURN_DELIVERED -> List.of();
        };
    }

    private static List<NotificationKind> forSeller(OrderChangedEvent event) {
        return switch (event.change()) {
            case PAID, CONFIRMED -> List.of(NotificationKind.SALE_NEW);
            case COMPLETED -> List.of(NotificationKind.SALE_COMPLETED);
            case CANCELLED ->
                switch (event.reason()) {
                    case NOT_SHIPPED -> List.of(NotificationKind.SALE_NOT_SHIPPED);
                    case NOT_ACCEPTED -> List.of();
                    case null, default -> List.of(NotificationKind.SALE_CANCELLED);
                };
            case RETURN_REQUESTED -> List.of(NotificationKind.SALE_RETURN_REQUESTED);
            case RETURNED -> event.reason() == null ? List.of() : List.of(NotificationKind.SALE_RETURNED);
            case RETURN_DELIVERED -> List.of(NotificationKind.SALE_RETURN_DELIVERED);
            case SHIPPED, DELIVERED, RETURN_REFUSED, REFUNDED -> List.of();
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
