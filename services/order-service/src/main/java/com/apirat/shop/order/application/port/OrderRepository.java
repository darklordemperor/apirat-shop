package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Orders after payment, when each one lives its own life. Until then they follow their checkout,
 * see {@link CheckoutRepository#transition}.
 */
public interface OrderRepository {

    Optional<Order> findById(UUID id);

    /** Newest first. */
    OrderPage findForCustomer(String customerKeycloakSub, int page, int size);

    /** Only orders that were paid at some point. {@code status} may be null for all of them. */
    OrderPage findForSeller(String sellerKeycloakSub, OrderStatus status, int page, int size);

    /** Returns false when the order already left the expected state. */
    boolean transition(UUID id, OrderStatus from, OrderStatus to, Instant now);

    /** PAID to CANCELLED with a refund pending. Returns false when the order is not PAID any more. */
    boolean cancelPaid(UUID id, CancelReason reason, Instant now);

    /** A refund that succeeded never changes again. */
    void updateRefundStatus(UUID id, RefundStatus status, Instant now);

    /** Orders that have been in the given state since {@code changedUntil} or longer. */
    List<UUID> findUnchangedSince(OrderStatus status, Instant changedUntil, int limit);

    record OrderPage(List<Order> items, int page, int size, long totalItems) {
    }
}
