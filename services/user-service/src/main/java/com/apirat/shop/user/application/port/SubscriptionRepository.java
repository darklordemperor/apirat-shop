package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.PurchaseStatus;
import com.apirat.shop.user.domain.model.Subscription;
import com.apirat.shop.user.domain.model.SubscriptionPurchase;
import com.apirat.shop.user.domain.model.SubscriptionTerm;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository {

    /** Terms that have not ended yet, oldest first. */
    Subscription findSubscription(UUID userId, Instant now);

    Optional<SubscriptionTerm> findTerm(UUID termId);

    /** Also when it is over. */
    Optional<SubscriptionTerm> findLastTerm(UUID userId);

    void insertTerm(SubscriptionTerm term, Instant now);

    /** Stores the tier and the full price. */
    void updateTerm(SubscriptionTerm term, Instant now);

    void insertPurchase(SubscriptionPurchase purchase);

    Optional<SubscriptionPurchase> findPurchase(UUID purchaseId);

    /** The purchase waiting for payment, also when its payment window has passed. */
    Optional<SubscriptionPurchase> findPendingPurchase(UUID userId);

    /** Succeeds only while the purchase is still waiting for payment. */
    boolean decidePurchase(UUID purchaseId, PurchaseStatus decision, Instant now);
}
