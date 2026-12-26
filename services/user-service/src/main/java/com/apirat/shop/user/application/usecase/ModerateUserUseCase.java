package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.IdentityProvider;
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
    private final ShopStaffUseCase staff;
    private final AdminActionLog actions;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ModerateUserUseCase(
            UserAccountRepository users,
            IdentityProvider identityProvider,
            ShopStaffUseCase staff,
            AdminActionLog actions,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        this.users = users;
        this.identityProvider = identityProvider;
        this.staff = staff;
        this.actions = actions;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * For a user who lost the phone and cannot log in any more. Not for admins: one admin could then weaken the login of
     * another.
     */
    public void removeAuthenticators(UUID userId, Admin admin) {
        transactions.inTransaction(() -> {
            UserAccount user =
                    users.findByIdForUpdate(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
            if (identityProvider.isAdmin(user.keycloakSub())) {
                throw new BusinessConflictException(
                        "admin-login-protected", "The authenticator of an admin cannot be removed here");
            }
            actions.append(
                    admin, "AUTHENTICATOR_REMOVED", new Target(userId, user.username()), null, Instant.now(clock));
            identityProvider.removeAuthenticators(user.keycloakSub());
            return null;
        });
    }

    public UserAccount setBlocked(UUID userId, boolean blocked, Admin admin, String reason) {
        return transactions.inTransaction(() -> {
            UserAccount user =
                    users.findByIdForUpdate(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
            if (blocked && identityProvider.isAdmin(user.keycloakSub())) {
                throw new BusinessConflictException("admin-not-blockable", "Admin accounts cannot be blocked");
            }

            UserAccount result = user;
            if (user.blocked() != blocked) {
                Instant now = Instant.now(clock);
                result = users.updateBlocked(userId, blocked, now);
                actions.append(
                        admin,
                        blocked ? "USER_BLOCKED" : "USER_UNBLOCKED",
                        new Target(userId, user.username()),
                        reason,
                        now);
                outbox.append(
                        UserBlockedEvent.TOPIC,
                        "user",
                        userId.toString(),
                        now,
                        new UserBlockedEvent(userId, user.keycloakSub(), blocked, now));
                staff.onBlockedChanged(user.keycloakSub(), now);
            }
            // Applied even when the flag is unchanged, so repeating the request repairs any drift.
            identityProvider.setLoginEnabled(user.keycloakSub(), !blocked);
            return result;
        });
    }
}
