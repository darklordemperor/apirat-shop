package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.OrderStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CheckoutRepository {

    /** Returns false, storing nothing, when this customer already used the idempotency key. */
    boolean insert(Checkout checkout, String idempotencyKey, String requestFingerprint);

    Optional<PlacedRequest> findByIdempotencyKey(String customerKeycloakSub, String idempotencyKey);

    Optional<Checkout> findById(UUID id);

    /**
     * Moves the checkout and its orders when it is still in the expected state. Returns false otherwise,
     * which makes late or repeated saga messages harmless.
     */
    boolean transition(UUID id, OrderStatus from, Transition to, Instant now);

    /** Checkouts placed until then that still wait for inventory-service. */
    List<UUID> findStockUndecided(Instant placedUntil, int limit);

    /** Checkouts whose payment deadline has passed. */
    List<UUID> findPaymentExpired(Instant now, int limit);

    record PlacedRequest(UUID checkoutId, String requestFingerprint) {}

    record Transition(OrderStatus status, CancelReason cancelReason, Instant paymentExpiresAt) {

        public static Transition awaitPayment(Instant expiresAt) {
            return new Transition(OrderStatus.PENDING_PAYMENT, null, expiresAt);
        }

        /** Also when the customer pays on delivery: the seller can send it. */
        public static Transition paid() {
            return new Transition(OrderStatus.PAID, null, null);
        }

        public static Transition cancelled(CancelReason reason) {
            return new Transition(OrderStatus.CANCELLED, reason, null);
        }
    }
}
