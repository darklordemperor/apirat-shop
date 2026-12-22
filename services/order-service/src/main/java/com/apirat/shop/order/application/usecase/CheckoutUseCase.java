package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.order.application.port.CartRepository;
import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.application.port.CheckoutRepository;
import com.apirat.shop.order.application.port.CheckoutRepository.PlacedRequest;
import com.apirat.shop.order.application.port.CheckoutRepository.Transition;
import com.apirat.shop.order.application.port.EventOutbox;
import com.apirat.shop.order.application.port.ProcessedEvents;
import com.apirat.shop.order.application.port.TransactionRunner;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.CartLine;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.PricedLine;
import com.apirat.shop.order.domain.model.ShippingAddress;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Orchestrates the checkout saga:
 * PENDING_STOCK -> (stock reserved) PENDING_PAYMENT -> (charged) PAID, or CANCELLED with compensation.
 * Every transition is a conditional update plus an outbox event in one transaction; the event tells
 * inventory-service to commit or release stock and mock-payment-service to cancel or refund.
 */
public class CheckoutUseCase {

    private static final int EXPIRY_BATCH_SIZE = 100;

    private final CheckoutRepository checkouts;
    private final CartRepository carts;
    private final CatalogClient catalog;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final Duration paymentWindow;

    public CheckoutUseCase(
            CheckoutRepository checkouts,
            CartRepository carts,
            CatalogClient catalog,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            Duration paymentWindow
    ) {
        this.checkouts = checkouts;
        this.carts = carts;
        this.catalog = catalog;
        this.processedEvents = processedEvents;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
        this.paymentWindow = paymentWindow;
    }

    /** {@code expectedTotal} is the amount the customer agreed to, so a price change never surprises them. */
    public record PlaceCommand(Set<UUID> variantIds, BigDecimal expectedTotal, ShippingAddress shippingAddress) {
    }

    public Checkout place(String customerKeycloakSub, String idempotencyKey, PlaceCommand command) {
        String fingerprint = fingerprint(command);
        Optional<PlacedRequest> replayed = checkouts.findByIdempotencyKey(customerKeycloakSub, idempotencyKey);
        if (replayed.isPresent()) {
            return replay(replayed.get(), fingerprint);
        }

        Checkout checkout = Checkout.place(
                customerKeycloakSub,
                priceSelectedLines(customerKeycloakSub, command.variantIds()),
                command.shippingAddress(),
                Instant.now(clock));
        if (checkout.grandTotal().compareTo(command.expectedTotal()) != 0) {
            throw new BusinessConflictException("Prices changed since the cart was loaded; please review the cart");
        }

        boolean inserted = transactions.inTransaction(() -> {
            boolean stored = checkouts.insert(checkout, idempotencyKey, fingerprint);
            if (stored) {
                publish(checkout, checkout.createdAt());
            }
            return stored;
        });
        if (!inserted) {
            // The same request arrived twice at the same moment and the other one won
            return replay(
                    checkouts.findByIdempotencyKey(customerKeycloakSub, idempotencyKey).orElseThrow(), fingerprint);
        }
        return checkout;
    }

    public Checkout getCheckout(String customerKeycloakSub, UUID checkoutId) {
        return checkouts.findById(checkoutId)
                .filter(checkout -> checkout.customerKeycloakSub().equals(customerKeycloakSub))
                .orElseThrow(() -> new ResourceNotFoundException("Checkout not found"));
    }

    /**
     * Cancels everything while it is unpaid. Afterwards each order is cancelled on its own, see
     * {@link OrderLifecycleUseCase#cancel}. Repeating the call returns the cancelled checkout.
     */
    public Checkout cancel(String customerKeycloakSub, UUID checkoutId) {
        getCheckout(customerKeycloakSub, checkoutId);
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            // In saga order, so a reservation arriving in between is still caught
            cancelAndRestoreCart(checkoutId, OrderStatus.PENDING_STOCK, CancelReason.CUSTOMER_CANCELLED, now);
            cancelAndRestoreCart(checkoutId, OrderStatus.PENDING_PAYMENT, CancelReason.CUSTOMER_CANCELLED, now);
            Checkout current = checkouts.findById(checkoutId).orElseThrow();
            if (current.status() != OrderStatus.CANCELLED) {
                throw new BusinessConflictException("Checkout is already paid; cancel its orders instead");
            }
            return current;
        });
    }

    public void onStockDecided(UUID eventId, StockReservationDecidedEvent event) {
        applyOnce(eventId, StockReservationDecidedEvent.TOPIC, now -> {
            if (!event.reserved()) {
                cancel(event.checkoutId(), OrderStatus.PENDING_STOCK, CancelReason.OUT_OF_STOCK, now);
                return;
            }
            transition(event.checkoutId(), OrderStatus.PENDING_STOCK,
                    Transition.awaitPayment(now.plus(paymentWindow)), now)
                    .ifPresent(checkout -> carts.remove(
                            checkout.customerKeycloakSub(),
                            checkout.lines().stream().map(CartLine::variantId).toList()));
        });
    }

    /**
     * A charge that arrives after the checkout was cancelled changes nothing here: mock-payment-service
     * refunds it when it receives the CANCELLED event.
     */
    public void onPaymentDecided(UUID eventId, PaymentDecidedEvent event) {
        applyOnce(eventId, PaymentDecidedEvent.TOPIC, now -> {
            if (event.succeeded()) {
                transition(event.checkoutId(), OrderStatus.PENDING_PAYMENT, Transition.paid(), now);
            } else {
                cancelAndRestoreCart(event.checkoutId(), OrderStatus.PENDING_PAYMENT, CancelReason.PAYMENT_FAILED, now);
            }
        });
    }

    /** Releases the stock of checkouts nobody paid for. Returns how many were cancelled. */
    public int cancelExpired() {
        Instant now = Instant.now(clock);
        List<UUID> expired = checkouts.findPaymentExpired(now, EXPIRY_BATCH_SIZE);
        expired.forEach(id -> transactions.inTransaction(() -> {
            cancelAndRestoreCart(id, OrderStatus.PENDING_PAYMENT, CancelReason.PAYMENT_EXPIRED, now);
            return null;
        }));
        return expired.size();
    }

    private void cancelAndRestoreCart(UUID checkoutId, OrderStatus from, CancelReason reason, Instant now) {
        cancel(checkoutId, from, reason, now)
                .ifPresent(checkout -> carts.restore(checkout.customerKeycloakSub(), checkout.lines(), now));
    }

    private Optional<Checkout> cancel(UUID checkoutId, OrderStatus from, CancelReason reason, Instant now) {
        return transition(checkoutId, from, Transition.cancelled(reason), now);
    }

    /** Empty when the checkout already left the expected state. */
    private Optional<Checkout> transition(UUID checkoutId, OrderStatus from, Transition to, Instant now) {
        if (!checkouts.transition(checkoutId, from, to, now)) {
            return Optional.empty();
        }
        Checkout changed = checkouts.findById(checkoutId).orElseThrow();
        publish(changed, now);
        return Optional.of(changed);
    }

    private void publish(Checkout checkout, Instant now) {
        outbox.append(CheckoutStatusChangedEvent.TOPIC, "checkout", checkout.id().toString(), now,
                new CheckoutStatusChangedEvent(
                        checkout.id(),
                        checkout.customerKeycloakSub(),
                        CheckoutStatusChangedEvent.Status.valueOf(checkout.status().name()),
                        checkout.grandTotal(),
                        checkout.lines().stream()
                                .map(line -> new CheckoutStatusChangedEvent.Item(line.variantId(), line.quantity()))
                                .toList(),
                        checkout.paymentExpiresAt(),
                        now));
    }

    private void applyOnce(UUID eventId, String eventType, Consumer<Instant> change) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, eventType, now)) {
                change.accept(now);
            }
            return null;
        });
    }

    private List<PricedLine> priceSelectedLines(String customerKeycloakSub, Set<UUID> variantIds) {
        List<CartLine> selected = carts.findLines(customerKeycloakSub).stream()
                .filter(line -> variantIds.contains(line.variantId()))
                .toList();
        if (selected.size() != variantIds.size()) {
            throw new BusinessConflictException("Some items are no longer in the cart");
        }
        Map<UUID, VariantSnapshot> variants = catalog.findVariants(variantIds).stream()
                .filter(VariantSnapshot::sellable)
                .collect(Collectors.toMap(VariantSnapshot::variantId, Function.identity()));
        if (variants.size() != selected.size()) {
            throw new BusinessConflictException("Some items are no longer available");
        }
        return selected.stream().map(line -> new PricedLine(variants.get(line.variantId()), line.quantity())).toList();
    }

    private Checkout replay(PlacedRequest placed, String fingerprint) {
        if (!placed.requestFingerprint().equals(fingerprint)) {
            throw new BusinessConflictException("Idempotency-Key was already used for a different request");
        }
        return checkouts.findById(placed.checkoutId()).orElseThrow();
    }

    private static String fingerprint(PlaceCommand command) {
        ShippingAddress address = command.shippingAddress();
        String canonical = String.join("\u0000",
                command.variantIds().stream().map(UUID::toString).sorted().collect(Collectors.joining(",")),
                command.expectedTotal().stripTrailingZeros().toPlainString(),
                address.recipientName(), address.phone(), address.address());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", ex);
        }
    }
}
