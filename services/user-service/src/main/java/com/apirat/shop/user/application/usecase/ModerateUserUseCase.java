package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.user.application.port.EventOutbox;
import com.apirat.shop.user.application.port.IdentityProvider;
import com.apirat.shop.user.application.port.TransactionRunner;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.exception.ResourceNotFoundException;
import com.apirat.shop.user.domain.model.UserAccount;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Admin block/unblock. Admin accounts can never be blocked.
 */
public class ModerateUserUseCase {

    private final UserAccountRepository users;
    private final IdentityProvider identityProvider;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ModerateUserUseCase(
            UserAccountRepository users,
            IdentityProvider identityProvider,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.users = users;
        this.identityProvider = identityProvider;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    public UserAccount setBlocked(UUID userId, boolean blocked) {
        return transactions.inTransaction(() -> {
            UserAccount user = users.findByIdForUpdate(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found"));
            if (blocked && identityProvider.isAdmin(user.keycloakSub())) {
                throw new BusinessConflictException("Admin accounts cannot be blocked");
            }

            UserAccount result = user;
            if (user.blocked() != blocked) {
                Instant now = Instant.now(clock);
                result = users.updateBlocked(userId, blocked, now);
                outbox.append(
                        UserBlockedEvent.TOPIC,
                        "user",
                        userId.toString(),
                        now,
                        new UserBlockedEvent(userId, user.keycloakSub(), blocked, now));
            }
            // Applied even when the flag is unchanged, so repeating the request repairs any drift.
            identityProvider.setLoginEnabled(user.keycloakSub(), !blocked);
            return result;
        });
    }
}
