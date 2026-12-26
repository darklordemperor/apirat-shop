package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.OrderEmail;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Every method runs in the transaction of the caller. */
public interface OrderEmailQueue {

    void add(OrderEmail email);

    /** The one that waits longest. Nobody else gets it until the transaction ends. */
    Optional<OrderEmail> lockNextDue(Instant now);

    void remove(UUID id);

    void retryAt(UUID id, Instant nextAttempt);
}
