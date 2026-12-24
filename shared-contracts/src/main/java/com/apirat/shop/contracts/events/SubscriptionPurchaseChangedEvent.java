package com.apirat.shop.contracts.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by user-service on topic user.subscription-purchase-changed.v1, keyed by purchaseId.
 * mock-payment-service opens a payment under the purchase id, or closes it (refunding a completed charge)
 * when the customer picked another plan instead. The charge is answered with {@link PaymentDecidedEvent}.
 * With {@code chargeWallet} the customer agreed before to pay from the wallet, so it is charged at once. It is null,
 * which means no, in events from before there were renewals.
 */
public record SubscriptionPurchaseChangedEvent(
        UUID purchaseId,
        String customerKeycloakSub,
        Status status,
        BigDecimal amount,
        Instant paymentExpiresAt,
        Boolean chargeWallet,
        Instant changedAt
) {
    public static final String TOPIC = "user.subscription-purchase-changed.v1";

    public enum Status {
        OPENED,
        CANCELLED
    }
}
