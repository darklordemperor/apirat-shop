package com.apirat.shop.user.application.usecase;

import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.PushSender;
import com.apirat.shop.user.application.port.PushSubscriptionRepository;
import com.apirat.shop.user.application.port.PushSubscriptionRepository.WaitingPush;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.model.Language;
import com.apirat.shop.user.domain.model.PushSubscription;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shows notifications in the browsers of a user that asked for it, also while the website is closed. */
public class PushUseCase {

    private static final Logger log = LoggerFactory.getLogger(PushUseCase.class);
    private static final int MAX_BROWSERS = 10;
    private static final int MAX_ATTEMPTS = 6;

    private final PushSubscriptionRepository subscriptions;
    private final PushSender sender;
    private final TransactionRunner transactions;
    private final Clock clock;

    public PushUseCase(
            PushSubscriptionRepository subscriptions, PushSender sender, TransactionRunner transactions, Clock clock) {
        this.subscriptions = subscriptions;
        this.sender = sender;
        this.transactions = transactions;
        this.clock = clock;
    }

    public String publicKey() {
        return sender.publicKey();
    }

    public List<String> findEndpoints(String keycloakSub) {
        return subscriptions.findEndpoints(keycloakSub);
    }

    public void subscribe(
            String keycloakSub, String endpoint, String browserKey, String authSecret, Language language) {
        if (!PushSubscription.isPushService(endpoint) || !sender.canEncryptFor(browserKey, authSecret)) {
            throw new BusinessConflictException(
                    "push-not-supported", "This is not a subscription of a browser that is supported");
        }
        transactions.inTransaction(() -> {
            subscriptions.save(
                    new PushSubscription(UUID.randomUUID(), keycloakSub, endpoint, browserKey, authSecret, language),
                    MAX_BROWSERS,
                    Instant.now(clock));
            return null;
        });
    }

    /** Returns false when there is nothing to do. */
    public boolean sendNext() {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            Optional<WaitingPush> next = subscriptions.lockNextDue(now);
            next.ifPresent(push -> send(push, now));
            return next.isPresent();
        });
    }

    private void send(WaitingPush push, Instant now) {
        // Whoever has the website open has seen it by now
        if (push.notification().read()) {
            subscriptions.remove(push);
            return;
        }
        PushSubscription browser = push.subscription();
        switch (sender.send(browser, PushText.of(push.notification(), browser.language()))) {
            case SENT -> subscriptions.remove(push);
            case SUBSCRIPTION_ENDED -> subscriptions.delete(browser.id());
            case REFUSED -> {
                log.warn(
                        "The push service refused notification {}",
                        push.notification().id());
                subscriptions.remove(push);
            }
            case TRY_LATER -> {
                if (push.attempts() + 1 >= MAX_ATTEMPTS) {
                    log.warn(
                            "Gave up on sending notification {} to a browser",
                            push.notification().id());
                    subscriptions.remove(push);
                } else {
                    // 1, 4, 16, 64 and 256 minutes
                    subscriptions.retryAt(push, now.plus(Duration.ofMinutes(1L << (2 * push.attempts()))));
                }
            }
        }
    }
}
