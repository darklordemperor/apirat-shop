package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.SubscriptionRenewal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRenewalRepository {

    Optional<SubscriptionRenewal> find(UUID userId);

    /** Keeps what the customer was told already. */
    void switchOn(UUID userId, Instant now);

    void switchOff(UUID userId);

    void save(SubscriptionRenewal renewal);

    /** Returns false when the customer knows already that the charge failed, or does not want to renew any more. */
    boolean markFailed(UUID userId);

    /**
     * Users with something to do: their last term ends before {@code endingBefore}, and they were not told about it yet
     * or the time of the next charge has come. Not those who are blocked.
     */
    List<UUID> findDue(Instant endingBefore, Instant now, int limit);
}
