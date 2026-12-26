package com.apirat.shop.user.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * News for one user. {@code orderId} and {@code productName} are null when it is not about an order;
 * {@code otherProducts} counts the products of the order that are not named. {@code productSlug} is given for news about
 * a product, and {@code price} when it became cheaper.
 */
public record Notification(
        UUID id,
        String recipientKeycloakSub,
        NotificationKind kind,
        UUID orderId,
        String shopName,
        String productName,
        int otherProducts,
        String productSlug,
        BigDecimal price,
        Instant createdAt,
        boolean read) {

    /** From the marketplace itself, with the tier in the place of a product. */
    public static Notification aboutMembership(
            String recipientKeycloakSub, NotificationKind kind, MembershipTier tier, BigDecimal price, Instant now) {
        String name = tier.name().charAt(0) + tier.name().substring(1).toLowerCase(Locale.ROOT);
        return new Notification(
                UUID.randomUUID(), recipientKeycloakSub, kind, null, "Apirat Shop", name, 0, null, price, now, false);
    }

    /** From the marketplace itself, with the code in the place of a product. */
    public static Notification aboutCoupon(String recipientKeycloakSub, String code, Instant now) {
        return new Notification(
                UUID.randomUUID(),
                recipientKeycloakSub,
                NotificationKind.COUPON_EXPIRES,
                null,
                "Apirat Shop",
                code,
                0,
                null,
                null,
                now,
                false);
    }

    public static Notification aboutShop(
            String recipientKeycloakSub, NotificationKind kind, String shopName, Instant now) {
        return new Notification(
                UUID.randomUUID(), recipientKeycloakSub, kind, null, shopName, null, 0, null, null, now, false);
    }
}
