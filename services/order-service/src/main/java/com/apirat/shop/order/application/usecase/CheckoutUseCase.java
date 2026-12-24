package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent.Change;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.order.application.port.BlockedSellers;
import com.apirat.shop.order.application.port.BundleRepository;
import com.apirat.shop.order.application.port.CartRepository;
import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.application.port.CheckoutMetrics;
import com.apirat.shop.order.application.port.CheckoutRepository;
import com.apirat.shop.order.application.port.CheckoutRepository.PlacedRequest;
import com.apirat.shop.order.application.port.CheckoutRepository.Transition;
import com.apirat.shop.order.application.port.CouponRepository;
import com.apirat.shop.order.application.port.MembershipClient;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.Bundle;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Carrier;
import com.apirat.shop.order.domain.model.CartLine;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.Coupon;
import com.apirat.shop.order.domain.model.CouponIssuer;
import com.apirat.shop.order.domain.model.CouponSelection;
import com.apirat.shop.order.domain.model.MemberBenefits;
import com.apirat.shop.order.domain.model.Membership;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.PricedLine;
import com.apirat.shop.order.domain.model.Quote;
import com.apirat.shop.order.domain.model.ShippingAddress;
import com.apirat.shop.order.domain.model.ShippingZone;
import com.apirat.shop.order.domain.model.ShopLines;
import com.apirat.shop.order.domain.model.VariantSnapshot;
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
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Orchestrates the checkout saga:
 * PENDING_STOCK -> (stock reserved) PENDING_PAYMENT -> (charged) PAID, or CANCELLED with compensation.
 * Every transition is a conditional update plus an outbox event in one transaction; the event tells
 * inventory-service to commit or release stock and mock-payment-service to cancel or refund.
 */
public class CheckoutUseCase {

    private static final Logger log = LoggerFactory.getLogger(CheckoutUseCase.class);

    private static final int EXPIRY_BATCH_SIZE = 100;

    private final CheckoutRepository checkouts;
    private final BlockedSellers blockedSellers;
    private final CartRepository carts;
    private final CatalogClient catalog;
    private final CouponRepository coupons;
    private final BundleRepository bundles;
    private final SaleClaims saleClaims;
    private final MembershipClient memberships;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final CheckoutMetrics metrics;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final Duration paymentWindow;
    private final Duration stockWindow;

    public CheckoutUseCase(
            CheckoutRepository checkouts,
            BlockedSellers blockedSellers,
            CartRepository carts,
            CatalogClient catalog,
            CouponRepository coupons,
            BundleRepository bundles,
            SaleClaims saleClaims,
            MembershipClient memberships,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            CheckoutMetrics metrics,
            TransactionRunner transactions,
            Clock clock,
            Duration paymentWindow,
            Duration stockWindow
    ) {
        this.checkouts = checkouts;
        this.blockedSellers = blockedSellers;
        this.carts = carts;
        this.catalog = catalog;
        this.coupons = coupons;
        this.bundles = bundles;
        this.saleClaims = saleClaims;
        this.memberships = memberships;
        this.processedEvents = processedEvents;
        this.outbox = outbox;
        this.metrics = metrics;
        this.transactions = transactions;
        this.clock = clock;
        this.paymentWindow = paymentWindow;
        this.stockWindow = stockWindow;
    }

    /** How to send the orders; {@code carriers} is by shop, and a shop without a choice uses its usual one. */
    public record DeliveryWish(ShippingZone zone, Map<UUID, Carrier> carriers) {
    }

    /** {@code expectedTotal} is the amount the customer agreed to, so a price change never surprises them. */
    public record PlaceCommand(
            Set<UUID> variantIds,
            List<String> couponCodes,
            BigDecimal expectedTotal,
            ShippingAddress shippingAddress,
            DeliveryWish delivery
    ) {
    }

    /** {@code removed} are the requested coupons that do not apply, each with its reason. */
    public record Preview(Quote quote, List<CouponSelection.Removed> removed, List<BundleHint> bundleHints) {
    }

    /** {@code missing}: see {@link Bundle#missing}. */
    public record BundleHint(Bundle bundle, int missing) {
    }

    /**
     * Prices the selected lines. A shop coupon that does not apply is replaced by the best platform coupon
     * of the same type.
     */
    public Preview preview(
            String customerKeycloakSub, Set<UUID> variantIds, List<String> couponCodes, DeliveryWish delivery) {
        Instant now = Instant.now(clock);
        List<PricedLine> unbundled = priceSelectedLines(customerKeycloakSub, variantIds);
        List<Bundle> running = findBundles(unbundled, now);
        List<PricedLine> lines = Bundle.apply(running, unbundled);
        List<ShopLines> shops = ShopLines.group(lines, delivery.zone(), delivery.carriers());
        CouponSelection selection = choose(
                customerKeycloakSub, couponCodes, coupons.findUsable(List.of(), now), shops, now).selection();
        return new Preview(Quote.of(shops, selection.applied()), selection.removed(), running.stream()
                .map(bundle -> new BundleHint(bundle, bundle.missing(lines)))
                .filter(hint -> hint.missing() > 0)
                .toList());
    }

    public Checkout place(String customerKeycloakSub, String idempotencyKey, PlaceCommand command) {
        String fingerprint = fingerprint(command);
        Optional<PlacedRequest> replayed = checkouts.findByIdempotencyKey(customerKeycloakSub, idempotencyKey);
        if (replayed.isPresent()) {
            return replay(replayed.get(), fingerprint);
        }

        Instant now = Instant.now(clock);
        Map<UUID, Carrier> carriers = command.delivery().carriers();
        List<PricedLine> lines = priceSelectedLines(customerKeycloakSub, command.variantIds());
        List<ShopLines> shops = ShopLines.group(
                Bundle.apply(findBundles(lines, now), lines), command.delivery().zone(), carriers);
        if (shops.stream().anyMatch(shop -> carriers.getOrDefault(shop.shopId(), shop.shipping().carrier())
                != shop.shipping().carrier())) {
            throw new BusinessConflictException(
                    "carrier-unavailable", "A shop no longer offers the chosen carrier; please review the cart");
        }
        // Nothing is replaced here: the customer agreed to exactly these coupons
        Choice choice = choose(customerKeycloakSub, command.couponCodes(), List.of(), shops, now);
        CouponSelection selection = choice.selection();
        if (!selection.removed().isEmpty()) {
            throw couponUnavailable(selection.removed().getFirst().code());
        }
        Checkout checkout = Checkout.place(
                customerKeycloakSub, Quote.of(shops, selection.applied()), command.shippingAddress(), now);
        if (checkout.grandTotal().compareTo(command.expectedTotal()) != 0) {
            throw new BusinessConflictException(
                    "price-changed", "Prices changed since the cart was loaded; please review the cart");
        }

        boolean inserted = transactions.inTransaction(() -> {
            boolean stored = checkouts.insert(checkout, idempotencyKey, fingerprint);
            if (stored) {
                saleClaims.take(checkout, shops);
                redeem(checkout, choice);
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
        unanswered.forEach(id -> transactions.inTransaction(() ->
                cancel(id, OrderStatus.PENDING_STOCK, CancelReason.STOCK_TIMEOUT, now)));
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
        }
        publish(changed, now);
        return Optional.of(changed);
    }

    private void publish(Checkout checkout, Instant now) {
        metrics.changed(checkout, now);
        // Later steps know only the order numbers, so this is where both can be found together
        log.info("Checkout {} is {} with orders {}", checkout.id(), checkout.status(),
                checkout.orders().stream().map(Order::id).toList());
        outbox.append(CheckoutStatusChangedEvent.TOPIC, "checkout", checkout.id().toString(), now,
                new CheckoutStatusChangedEvent(
                        checkout.id(),
                        checkout.customerKeycloakSub(),
                        CheckoutStatusChangedEvent.Status.valueOf(checkout.status().name()),
                        checkout.grandTotal(),
                        checkout.orders().stream()
                                .flatMap(order -> order.items().stream().map(item -> new CheckoutStatusChangedEvent.Item(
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

    /** {@code membership} is null when the customer has none or when no coupon asked for one. */
    private record Choice(CouponSelection selection, Membership membership) {
    }

    private Choice choose(
            String customerKeycloakSub,
            List<String> couponCodes,
            List<Coupon> replacements,
            List<ShopLines> shops,
            Instant now
    ) {
        List<String> codes = normalized(couponCodes);
        Map<String, Coupon> known = coupons.findByCodes(codes).stream()
                .collect(Collectors.toMap(Coupon::code, Function.identity()));
        Membership membership = needsMembership(known.values(), replacements)
                ? memberships.findOwnMembership().orElse(null)
                : null;
        MemberBenefits benefits = membership == null ? MemberBenefits.NONE : MemberBenefits.of(
                membership, coupons.countMemberCoupons(customerKeycloakSub, membership.periodStart()));
        return new Choice(
                CouponSelection.select(codes, known, replacements, shops, benefits,
                        coupons.findUsedUpBy(customerKeycloakSub), now), membership);
    }

    /** Asks user-service only when the answer matters, so other checkouts work without it. */
    private static boolean needsMembership(Collection<Coupon> requested, List<Coupon> replacements) {
        return requested.stream().anyMatch(Coupon::membersOnly)
                || requested.stream().anyMatch(coupon -> coupon.issuer() == CouponIssuer.SHOP)
                && replacements.stream().anyMatch(Coupon::membersOnly);
    }

    /** Quota first, then always by coupon id, so two checkouts taking the same coupons cannot deadlock. */
    private void redeem(Checkout checkout, Choice choice) {
        int memberCoupons = choice.selection().memberCoupons();
        if (memberCoupons > 0
                && !coupons.takeMemberQuota(checkout.customerKeycloakSub(), choice.membership(), memberCoupons)) {
            throw new BusinessConflictException(
                    "member-coupons-used-up", "The member coupons of this month are used up; please review the cart");
        }
        choice.selection().applied().stream()
                .sorted(Comparator.comparing(use -> use.coupon().id().toString()))
                .forEach(use -> {
                    Instant quotaPeriod = use.coupon().membersOnly() ? choice.membership().periodStart() : null;
                    if (!coupons.redeem(checkout.id(), use, quotaPeriod, checkout.createdAt())) {
                        throw couponUnavailable(use.coupon().code());
                    }
                });
    }

    private static BusinessConflictException couponUnavailable(String code) {
        return new BusinessConflictException(
                "coupon-unavailable", "Coupon %s can no longer be used; please review the cart".formatted(code));
    }

    private static List<String> normalized(List<String> couponCodes) {
        return couponCodes.stream().map(ManageCouponsUseCase::normalizeCode).distinct().toList();
    }

    private List<PricedLine> priceSelectedLines(String customerKeycloakSub, Set<UUID> variantIds) {
        List<CartLine> selected = carts.findLines(customerKeycloakSub).stream()
                .filter(line -> variantIds.contains(line.variantId()))
                .toList();
        if (selected.size() != variantIds.size()) {
            throw new BusinessConflictException("cart-changed", "Some items are no longer in the cart");
        }
        Map<UUID, VariantSnapshot> variants = catalog.findVariants(variantIds).stream()
                .filter(VariantSnapshot::sellable)
                .collect(Collectors.toMap(VariantSnapshot::variantId, Function.identity()));
        if (variants.size() != selected.size()) {
            throw new BusinessConflictException("items-unavailable", "Some items are no longer available");
        }
        return selected.stream().map(line -> new PricedLine(variants.get(line.variantId()), line.quantity())).toList();
    }

    private List<Bundle> findBundles(List<PricedLine> lines, Instant now) {
        return bundles.findRunning(lines.stream().map(line -> line.variant().shopId()).distinct().toList(), now);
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
        String canonical = String.join("\u0000",
                command.variantIds().stream().map(UUID::toString).sorted().collect(Collectors.joining(",")),
                String.join(",", normalized(command.couponCodes())),
                command.expectedTotal().stripTrailingZeros().toPlainString(),
                address.recipientName(), address.phone(), address.address(),
                new TreeMap<>(command.delivery().carriers()).toString());
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", ex);
        }
    }
}
