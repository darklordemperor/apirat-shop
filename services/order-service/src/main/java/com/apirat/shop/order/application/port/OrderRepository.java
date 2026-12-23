package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import com.apirat.shop.order.domain.model.ReturnRequest;
import com.apirat.shop.order.domain.model.Shipment;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Orders after payment, when each one lives its own life. Until then they follow their checkout,
 * see {@link CheckoutRepository#transition}.
 */
public interface OrderRepository {

    Optional<Order> findById(UUID id);

    /** Newest first. */
    OrderPage findForCustomer(String customerKeycloakSub, OrderFilter filter, int page, int size);

    /** Only orders that were paid at some point. */
    OrderPage findForSeller(String sellerKeycloakSub, OrderFilter filter, int page, int size);

    /**
     * Orders of everybody, newest first. {@code numberOrPhone} is the beginning of the order id or the whole phone number
     * of the recipient; null when it does not matter.
     */
    OrderPage findAll(Set<OrderStatus> statuses, String numberOrPhone, int page, int size);

    /** Those an admin has to decide about, longest waiting first. */
    OrderPage findDisputedReturns(int page, int size);

    /** Returns false when the order is in none of the expected states. */
    boolean transition(UUID id, Set<OrderStatus> from, OrderStatus to, Instant now);

    /** PAID to SHIPPED. Returns false when the order is not PAID any more. */
    boolean ship(UUID id, Shipment shipment, Instant now);

    /** Returns false when the order is not SHIPPED. */
    boolean correctShipment(UUID id, Shipment shipment, Instant now);

    /** PAID to CANCELLED with a refund pending. Returns false when the order is not PAID any more. */
    boolean cancelPaid(UUID id, CancelReason reason, Instant now);

    /** SHIPPED to RETURN_REQUESTED. Returns false when the order is not SHIPPED. */
    boolean requestReturn(UUID id, ReturnRequest request);

    /** RETURN_REQUESTED to RETURN_DISPUTED. Returns false when there is no request to answer. */
    boolean refuseReturn(UUID id, String refusal, Instant now);

    /** To RETURNED with a refund pending, even if it is only about a part of the order. Returns false when the order is not in the expected state. */
    boolean acceptReturn(UUID id, OrderStatus from, Instant now);

    /**
     * Remembers how many of the returned units can be sold again. Returns false when the seller already said so before.
     */
    boolean restock(UUID id, Map<UUID, Integer> quantities, Instant now);

    void saveReturnShipment(UUID id, Shipment shipment);

    void saveReturnDecision(UUID id, String decision);

    /** A refund that succeeded never changes again; then this returns false. */
    boolean updateRefundStatus(UUID id, RefundStatus status, Instant now);

    /** Orders that have been in the given state since {@code changedUntil} or longer. */
    List<UUID> findUnchangedSince(OrderStatus status, Instant changedUntil, int limit);

    /** Orders of a customer that still have to be delivered, or for which money has to go back. */
    int countOpen(String customerKeycloakSub);

    /** What the seller gets for one order. */
    Earnings findEarnings(UUID orderId, BigDecimal commissionRate);

    /** The same for all orders of a seller that are paid but not completed yet. */
    Earnings sumPendingEarnings(String sellerKeycloakSub, BigDecimal commissionRate);

    /** {@code commission} is already taken off {@code sellerAmount}. */
    record Earnings(BigDecimal sellerAmount, BigDecimal commission) {
    }

    /**
     * No statuses means all of them. {@code number} is the beginning of the order id, as shown to customers and
     * sellers; null when it does not matter.
     */
    record OrderFilter(Set<OrderStatus> statuses, String number) {

        public OrderFilter {
            statuses = Set.copyOf(statuses);
            number = number == null || number.isBlank() ? null : number.strip().toLowerCase(Locale.ROOT);
        }
    }

    record OrderPage(List<Order> items, int page, int size, long totalItems) {
    }
}
