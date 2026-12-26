package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent.Change;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.order.application.port.BlockedSellers;
import com.apirat.shop.order.application.port.CartRepository;
import com.apirat.shop.order.application.port.CheckoutMetrics;
import com.apirat.shop.order.application.port.CheckoutRepository;
import com.apirat.shop.order.application.port.CheckoutRepository.PlacedRequest;
import com.apirat.shop.order.application.port.CheckoutRepository.Transition;
import com.apirat.shop.order.application.port.CouponRepository;
import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.Bundle;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Carrier;
import com.apirat.shop.order.domain.model.CartLine;
import com.apirat.shop.order.domain.model.CashPolicy;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.CouponSelection;
import com.apirat.shop.order.domain.model.Gift;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.PricedLine;
import com.apirat.shop.order.domain.model.Quote;
import com.apirat.shop.order.domain.model.ShippingAddress;
import com.apirat.shop.order.domain.model.ShippingZone;
import com.apirat.shop.order.domain.model.ShopLines;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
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
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Orchestrates the checkout saga:
 * PENDING_STOCK -> (stock reserved) PENDING_PAYMENT -> (charged) PAID, or CANCELLED with compensation.
 * Who pays on delivery skips PENDING_PAYMENT; {@link OrderLifecycleUseCase} collects the cash of each parcel.
 * Every transition is a conditional update plus an outbox event in one transaction; the event tells
 * inventory-service to commit or release stock and mock-payment-service to cancel or refund.
 */
public class CheckoutUseCase {

    private static final Logger log = LoggerFactory.getLogger(CheckoutUseCase.class);

    private static final int EXPIRY_BATCH_SIZE = 100;

    private final CheckoutRepository checkouts;
    private final OrderRepository orders;
    private final BlockedSellers blockedSellers;
    private final CartRepository carts;
    private final CheckoutPricing pricing;
    private final CouponRepository coupons;
    private final SaleClaims saleClaims;
    private final LoyaltyPoints points;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final CheckoutMetrics metrics;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final Duration paymentWindow;
    private final Duration stockWindow;
    private final CashPolicy cashPolicy;

    public CheckoutUseCase(
            CheckoutRepository checkouts,
            OrderRepository orders,
            BlockedSellers blockedSellers,
            CartRepository carts,
            CheckoutPricing pricing,
            CouponRepository coupons,
            SaleClaims saleClaims,
            LoyaltyPoints points,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            CheckoutMetrics metrics,
            TransactionRunner transactions,
            Clock clock,
            Duration paymentWindow,
            Duration stockWindow,
            CashPolicy cashPolicy) {
        this.checkouts = checkouts;
        this.orders = orders;
        this.blockedSellers = blockedSellers;
        this.carts = carts;
        this.pricing = pricing;
        this.coupons = coupons;
        this.saleClaims = saleClaims;
        this.points = points;
        this.processedEvents = processedEvents;
        this.outbox = outbox;
        this.metrics = metrics;
        this.transactions = transactions;
        this.clock = clock;
        this.paymentWindow = paymentWindow;
        this.stockWindow = stockWindow;
        this.cashPolicy = cashPolicy;
    }

    /**
     * How to send the orders; {@code carriers} is by shop, and a shop without a choice uses its usual one. The shops in
     * {@code apart} send what they have now, and pre-orders later.
     */
    public record DeliveryWish(ShippingZone zone, Map<UUID, Carrier> carriers, Set<UUID> apart) {}

    /**
     * {@code expectedTotal} is the amount the customer agreed to, so a price change never surprises them. {@code gift} is
     * null unless the goods are a present.
     */
    public record PlaceCommand(
            Set<UUID> variantIds,
            List<String> couponCodes,
            BigDecimal expectedTotal,
            boolean usePoints,
            ShippingAddress shippingAddress,
            DeliveryWish delivery,
            Gift gift,
            boolean cashOnDelivery) {}

    /**
     * {@code removed} are the requested coupons that do not apply, each with its reason. Of the {@code pointsBalance}
     * only the {@code usablePoints} can lower the price of these goods. {@code cashRefusal} is null when the customer can
     * pay on delivery.
     */
    public record Preview(
            Quote quote,
            List<CouponSelection.Removed> removed,
            List<BundleHint> bundleHints,
            int pointsBalance,
            int usablePoints,
            CashPolicy.Refusal cashRefusal) {}

    /** {@code missing}: see {@link Bundle#missing}. */
    public record BundleHint(Bundle bundle, int missing) {}

    /**
     * Prices the selected lines. A shop coupon that does not apply is replaced by the best platform coupon
     * of the same type.
     */
    public Preview preview(
            String customerKeycloakSub,
            Set<UUID> variantIds,
            List<String> couponCodes,
            boolean usePoints,
            DeliveryWish delivery) {
        Instant now = Instant.now(clock);
        List<PricedLine> unbundled = pricing.priceSelectedLines(customerKeycloakSub, variantIds);
        List<Bundle> running = pricing.findBundles(unbundled, now);
        List<PricedLine> lines = Bundle.apply(running, unbundled);
        List<ShopLines> shops = ShopLines.group(lines, delivery.zone(), delivery.carriers(), delivery.apart());
        CouponSelection selection = pricing.choose(
                        customerKeycloakSub, couponCodes, coupons.findUsable(List.of(), now), shops, now)
                .selection();
        Quote quote = Quote.of(shops, selection.applied());
        int balance = points.balance(customerKeycloakSub, now);
        Quote cheaper = quote.withPoints(balance);
        Quote chosen = usePoints ? cheaper : quote;
        return new Preview(
                chosen,
                selection.removed(),
                running.stream()
                        .map(bundle -> new BundleHint(bundle, bundle.missing(lines)))
                        .filter(hint -> hint.missing() > 0)
                        .toList(),
                balance,
                cheaper.pointsDiscount().intValueExact(),
                cashRefusal(customerKeycloakSub, chosen.grandTotal(), now));
    }

    private CashPolicy.Refusal cashRefusal(String customerKeycloakSub, BigDecimal total, Instant now) {
        return cashPolicy.refusal(total, orders.countNotAccepted(customerKeycloakSub, now.minus(cashPolicy.within())));
    }

    /** What the customer can pick from for the selected lines: see {@link CouponSelection#usable}. */
    public List<CouponSelection.Applied> findUsableCoupons(
            String customerKeycloakSub, Set<UUID> variantIds, DeliveryWish delivery) {
        Instant now = Instant.now(clock);
        List<PricedLine> lines = pricing.priceSelectedLines(customerKeycloakSub, variantIds);
        return pricing.findUsable(
                customerKeycloakSub,
                ShopLines.group(
                        Bundle.apply(pricing.findBundles(lines, now), lines),
                        delivery.zone(),
                        delivery.carriers(),
                        delivery.apart()),
                now);
    }

    public Checkout place(String customerKeycloakSub, String idempotencyKey, PlaceCommand command) {
        String fingerprint = fingerprint(command);
        Optional<PlacedRequest> replayed = checkouts.findByIdempotencyKey(customerKeycloakSub, idempotencyKey);
        if (replayed.isPresent()) {
            return replay(replayed.get(), fingerprint);
        }

        Instant now = Instant.now(clock);
        Map<UUID, Carrier> carriers = command.delivery().carriers();
        List<PricedLine> lines = pricing.priceSelectedLines(customerKeycloakSub, command.variantIds());
        List<ShopLines> shops = ShopLines.group(
                Bundle.apply(pricing.findBundles(lines, now), lines),
                command.delivery().zone(),
                carriers,
                command.delivery().apart());
        if (shops.stream()
                .anyMatch(shop ->
                        carriers.getOrDefault(shop.shopId(), shop.shipping().carrier())
                                != shop.shipping().carrier())) {
            throw new BusinessConflictException(
                    "carrier-unavailable", "A shop no longer offers the chosen carrier; please review the cart");
        }
        // Nothing is replaced here: the customer agreed to exactly these coupons
        CheckoutPricing.Choice choice =
                pricing.choose(customerKeycloakSub, command.couponCodes(), List.of(), shops, now);
        CouponSelection selection = choice.selection();
        if (!selection.removed().isEmpty()) {
            throw CheckoutPricing.couponUnavailable(
                    selection.removed().getFirst().code());
        }
        Quote quote = Quote.of(shops, selection.applied())
                .withPoints(command.usePoints() ? points.balance(customerKeycloakSub, now) : 0);
        Checkout checkout = Checkout.place(
                customerKeycloakSub, quote, command.shippingAddress(), command.gift(), command.cashOnDelivery(), now);
        if (checkout.grandTotal().compareTo(command.expectedTotal()) != 0) {
            throw new BusinessConflictException(
                    "price-changed", "Prices changed since the cart was loaded; please review the cart");
        }
        // Nobody pays for a present that they get
        if (command.cashOnDelivery()
                && (command.gift() != null || cashRefusal(customerKeycloakSub, checkout.grandTotal(), now) != null)) {
            throw new BusinessConflictException("cash-unavailable", "This order cannot be paid on delivery");
        }

        boolean inserted = transactions.inTransaction(() -> {
            boolean stored = checkouts.insert(checkout, idempotencyKey, fingerprint);
            if (stored) {
                saleClaims.take(checkout, shops);
                pricing.redeem(checkout, choice);
                points.take(checkout);
                publish(checkout, checkout.createdAt());
            }
            return stored;
        });
        if (!inserted) {
            // The same request arrived twice at the same moment and the other one won
            return replay(
                    checkouts
                            .findByIdempotencyKey(customerKeycloakSub, idempotencyKey)
                            .orElseThrow(),
                    fingerprint);
        }
        return checkout;
    }

    public Checkout getCheckout(String customerKeycloakSub, UUID checkoutId) {
        return checkouts
                .findById(checkoutId)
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
                throw new BusinessConflictException(
                        "checkout-paid", "Checkout is already paid; cancel its orders instead");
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
            boolean cash = checkouts
                    .findById(event.checkoutId())
                    .filter(Checkout::cashOnDelivery)
                    .isPresent();
            transition(
                            event.checkoutId(),
                            OrderStatus.PENDING_STOCK,
                            cash ? Transition.paid() : Transition.awaitPayment(now.plus(paymentWindow)),
                            now)
                    .ifPresent(checkout -> {
                        carts.remove(
                                checkout.customerKeycloakSub(),
                                checkout.lines().stream()
                                        .map(CartLine::variantId)
                                        .toList());
                        if (cash) {
                            checkout.orders()
                                    .forEach(order -> OrderNews.publish(outbox, order, Change.CONFIRMED, null, now));
                        }
                    });
        });
    }

    /**
     * A charge that arrives after the checkout was cancelled changes nothing here: mock-payment-service
     * refunds it when it receives the CANCELLED event.
     */
    public void onPaymentDecided(UUID eventId, PaymentDecidedEvent event) {
        applyOnce(eventId, PaymentDecidedEvent.TOPIC, now -> {
            if (event.succeeded()) {
                transition(event.checkoutId(), OrderStatus.PENDING_PAYMENT, Transition.paid(), now)
                        .ifPresent(checkout -> checkout.orders()
                                .forEach(order -> OrderNews.publish(outbox, order, Change.PAID, null, now)));
            } else {
                cancelAndRestoreCart(event.checkoutId(), OrderStatus.PENDING_PAYMENT, CancelReason.PAYMENT_FAILED, now);
            }
        });
    }

    /**
     * Releases the stock of checkouts nobody paid for, and closes those that never got an answer about their
     * stock, for example because the event ended in a dead-letter topic. Returns how many were cancelled.
     */
    public int cancelExpired() {
        Instant now = Instant.now(clock);
        List<UUID> unanswered = checkouts.findStockUndecided(now.minus(stockWindow), EXPIRY_BATCH_SIZE);
        // The goods leave the cart only once they are reserved, so there is nothing to restore
        unanswered.forEach(id -> transactions.inTransaction(
                () -> cancel(id, OrderStatus.PENDING_STOCK, CancelReason.STOCK_TIMEOUT, now)));
        List<UUID> expired = checkouts.findPaymentExpired(now, EXPIRY_BATCH_SIZE);
        expired.forEach(id -> transactions.inTransaction(() -> {
            cancelAndRestoreCart(id, OrderStatus.PENDING_PAYMENT, CancelReason.PAYMENT_EXPIRED, now);
            return null;
        }));
        return unanswered.size() + expired.size();
    }

    /**
     * Stops customers from paying for goods that a blocked seller will not send. The checkout is paid as a whole,
     * so the goods of the other shops go back to the cart. Returns how many were changed.
     */
    public int cancelOfBlockedSellers() {
        List<UUID> unpaid = blockedSellers.findUnpaidCheckouts(EXPIRY_BATCH_SIZE);
        unpaid.forEach(id -> transactions.inTransaction(() -> {
            cancelAndRestoreCart(id, OrderStatus.PENDING_PAYMENT, CancelReason.SELLER_BLOCKED, Instant.now(clock));
            return null;
        }));
        return unpaid.size();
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
        if (to.status() == OrderStatus.CANCELLED) {
            saleClaims.giveBack(changed.orders().stream().map(Order::id).toList(), now);
            coupons.returnUses(checkoutId, now);
            changed.orders().forEach(order -> points.giveBack(order, now));
        }
        publish(changed, now);
        return Optional.of(changed);
    }

    private void publish(Checkout checkout, Instant now) {
        metrics.changed(checkout, now);
        // Later steps know only the order numbers, so this is where both can be found together
        log.info(
                "Checkout {} is {} with orders {}",
                checkout.id(),
                checkout.status(),
                checkout.orders().stream().map(Order::id).toList());
        outbox.append(
                CheckoutStatusChangedEvent.TOPIC,
                "checkout",
                checkout.id().toString(),
                now,
                new CheckoutStatusChangedEvent(
                        checkout.id(),
                        checkout.customerKeycloakSub(),
                        CheckoutStatusChangedEvent.Status.valueOf(
                                checkout.status().name()),
                        checkout.grandTotal(),
                        checkout.orders().stream()
                                .flatMap(order -> order.items().stream()
                                        .map(item -> new CheckoutStatusChangedEvent.Item(
                                                item.variantId(), item.quantity(), order.id())))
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

    private Checkout replay(PlacedRequest placed, String fingerprint) {
        if (!placed.requestFingerprint().equals(fingerprint)) {
            throw new BusinessConflictException(
                    "key-reused", "Idempotency-Key was already used for a different request");
        }
        return checkouts.findById(placed.checkoutId()).orElseThrow();
    }

    private static String fingerprint(PlaceCommand command) {
        ShippingAddress address = command.shippingAddress();
        String canonical = String.join(
                "\u0000",
                command.variantIds().stream().map(UUID::toString).sorted().collect(Collectors.joining(",")),
                String.join(",", CheckoutPricing.normalized(command.couponCodes())),
                command.expectedTotal().stripTrailingZeros().toPlainString(),
                address.recipientName(),
                address.phone(),
                address.address(),
                new TreeMap<>(command.delivery().carriers())
                        + new TreeSet<>(command.delivery().apart()).toString(),
                String.valueOf(command.usePoints()));
        if (command.gift() != null) {
            canonical += "\u0000" + command.gift();
        }
        if (command.cashOnDelivery()) {
            canonical += "\u0000cash";
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", ex);
        }
    }
}
