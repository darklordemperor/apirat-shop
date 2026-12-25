package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.Mailer;
import com.apirat.shop.user.application.port.Mailer.MailNotSentException;
import com.apirat.shop.user.application.port.OrderEmailQueue;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.model.MessageSettings;
import com.apirat.shop.user.domain.model.OrderEmail;
import com.apirat.shop.user.domain.model.OrderEmail.Kind;
import com.apirat.shop.user.domain.model.UserAccount;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Customers get an email when an order was paid, sent and refunded, unless they switched that off. */
public class OrderEmailUseCase {

    private static final Logger log = LoggerFactory.getLogger(OrderEmailUseCase.class);
    private static final Duration LONGEST_WAIT = Duration.ofHours(1);
    /** Older news only confuse. */
    private static final Duration GIVE_UP_AFTER = Duration.ofDays(1);

    private final OrderEmailQueue queue;
    private final UserAccountRepository users;
    private final Mailer mailer;
    private final OrderEmailText text;
    private final TransactionRunner transactions;
    private final Clock clock;

    public OrderEmailUseCase(
            OrderEmailQueue queue,
            UserAccountRepository users,
            Mailer mailer,
            OrderEmailText text,
            TransactionRunner transactions,
            Clock clock) {
        this.queue = queue;
        this.users = users;
        this.mailer = mailer;
        this.text = text;
        this.transactions = transactions;
        this.clock = clock;
    }

    public MessageSettings getSettings(UserAccount user) {
        return users.findMessageSettings(user.id());
    }

    public void changeSettings(UserAccount user, MessageSettings settings) {
        users.updateMessageSettings(user.id(), settings);
    }

    /** Runs in the transaction that remembers the event. */
    void onOrderChanged(OrderChangedEvent event) {
        kindOf(event.change())
                .ifPresent(kind -> queue.add(new OrderEmail(
                        UUID.randomUUID(),
                        event.customerKeycloakSub(),
                        kind,
                        event.orderId(),
                        event.shopName(),
                        event.items().getFirst().productName(),
                        event.items().size() - 1,
                        event.amount(),
                        0,
                        Instant.now(clock))));
    }

    /** Returns false when there is nothing to do or the mail server has a problem, so it is better to wait. */
    public boolean sendNext() {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            Optional<OrderEmail> next = queue.lockNextDue(now);
            if (next.isEmpty()) {
                return false;
            }
            OrderEmail email = next.get();
            Optional<UserAccount> recipient = users.findByKeycloakSub(email.recipientKeycloakSub())
                    .filter(user -> !user.email().isBlank());
            // Asked now and not when it was queued: somebody who switched it off wants no more
            MessageSettings settings =
                    recipient.map(user -> users.findMessageSettings(user.id())).orElse(null);
            if (settings == null || !settings.orderEmails()) {
                queue.remove(email.id());
                return true;
            }
            try {
                mailer.send(
                        recipient.get().email(),
                        text.subject(email, settings.language()),
                        text.body(email, settings.language()));
                queue.remove(email.id());
                return true;
            } catch (MailNotSentException ex) {
                retryLater(email, now, ex);
                return false;
            }
        });
    }

    private void retryLater(OrderEmail email, Instant now, MailNotSentException problem) {
        // Neither the address nor the answer of the server, which can repeat it
        String cause = problem.getCause().getClass().getSimpleName();
        if (email.createdAt().plus(GIVE_UP_AFTER).isBefore(now)) {
            log.warn("Gave up on email {} about order {}: {}", email.id(), email.orderId(), cause);
            queue.remove(email.id());
            return;
        }
        Duration wait = Duration.ofMinutes(1L << Math.min(email.attempts(), 6));
        log.warn("Email {} about order {} could not be sent: {}", email.id(), email.orderId(), cause);
        queue.retryAt(email.id(), now.plus(wait.compareTo(LONGEST_WAIT) > 0 ? LONGEST_WAIT : wait));
    }

    private static Optional<Kind> kindOf(OrderChangedEvent.Change change) {
        return switch (change) {
            case PAID -> Optional.of(Kind.PAID);
            case SHIPPED -> Optional.of(Kind.SHIPPED);
            case REFUNDED -> Optional.of(Kind.REFUNDED);
            default -> Optional.empty();
        };
    }
}
