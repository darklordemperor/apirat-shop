package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import com.apirat.shop.order.domain.model.Shipment;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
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

    /** Returns false when the order is in none of the expected states. */
    boolean transition(UUID id, Set<OrderStatus> from, OrderStatus to, Instant now);

    /** PAID to SHIPPED. Returns false when the order is not PAID any more. */
    boolean ship(UUID id, Shipment shipment, Instant now);

    /** Returns false when the order is not SHIPPED. */
    boolean correctShipment(UUID id, Shipment shipment, Instant now);

    /** PAID to CANCELLED, with a refund pending unless it was to be paid on delivery. Returns false when the order is not PAID any more. */
    boolean cancelPaid(UUID id, CancelReason reason, Instant now);

    /** SHIPPED to CANCELLED. Returns false unless the customer still has to pay for the parcel. */
    boolean cancelNotAccepted(UUID id, Instant now);

    /** Returns false when it is not paid on delivery, or paid already. */
    boolean collectCash(UUID id, Instant now);

    /** How many parcels of the customer came back to a seller unpaid. */
    int countNotAccepted(String customerKeycloakSub, Instant since);

    /** A refund that succeeded never changes again; then this returns false. */
    boolean updateRefundStatus(UUID id, RefundStatus status, Instant now);

    /** Orders that have been in the given state since {@code changedUntil} or longer. */
    List<UUID> findUnchangedSince(OrderStatus status, Instant changedUntil, int limit);

    /** Orders of a customer that still have to be delivered, or for which money has to go back. */
    int countOpen(String customerKeycloakSub);

    /** Paid orders that a seller has to send, the most urgent first. */
    OrderPage findToShip(String sellerKeycloakSub, int limit);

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

    record OrderPage(List<Order> items, int page, int size, long totalItems) {}
}
