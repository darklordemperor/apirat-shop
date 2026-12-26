package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.PersonalData;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.IdentityProvider;
import com.apirat.shop.user.application.port.OpenBusiness;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.exception.ResourceNotFoundException;
import com.apirat.shop.user.domain.model.UserAccount;
import java.time.Clock;
import java.time.Instant;

/**
 * A customer deletes their own account. Other services hear about it and remove what they know, see
 * {@link AccountDeletedEvent}. Sellers and admins cannot do it: others depend on their shops and decisions.
 */
public class DeleteAccountUseCase {

    private final UserAccountRepository users;
    private final IdentityProvider identityProvider;
    private final OpenBusiness openBusiness;
    private final ShopStaffUseCase staff;
    private final PersonalData personalData;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public DeleteAccountUseCase(
            UserAccountRepository users,
            IdentityProvider identityProvider,
            OpenBusiness openBusiness,
            ShopStaffUseCase staff,
            PersonalData personalData,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        this.users = users;
        this.identityProvider = identityProvider;
        this.openBusiness = openBusiness;
        this.staff = staff;
        this.personalData = personalData;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** {@code typedUsername} shows that it is meant; {@code giveUpBalance} that the money in the wallet may be lost. */
    public void delete(UserAccount account, String typedUsername, boolean giveUpBalance) {
        if (!account.username().equalsIgnoreCase(typedUsername.strip())) {
            throw new BusinessConflictException(
                    "username-does-not-match", "The username is not the one of the account");
        }
        if (openBusiness.countOpenOrders() > 0) {
            throw new BusinessConflictException("orders-still-open", "Some orders are not finished yet");
        }
        if (!giveUpBalance && openBusiness.walletBalance().signum() > 0) {
            throw new BusinessConflictException("wallet-not-empty", "There is still money in the wallet");
        }
        transactions.inTransaction(() -> {
            // Locked, so nobody approves a shop for this account meanwhile
            users.findByIdForUpdate(account.id()).orElseThrow(() -> new ResourceNotFoundException("User not found"));
            if (identityProvider.isSeller(account.keycloakSub()) || identityProvider.isAdmin(account.keycloakSub())) {
                throw new BusinessConflictException(
                        "account-has-duties", "Sellers and admins cannot delete an account");
            }
            Instant now = Instant.now(clock);
            staff.leaveAll(account.keycloakSub(), now);
            personalData.erase(account.keycloakSub());
            outbox.append(
                    AccountDeletedEvent.TOPIC,
                    "user",
                    account.id().toString(),
                    now,
                    new AccountDeletedEvent(account.id(), account.keycloakSub(), now));
            // Last: it cannot be undone when something before it fails
            identityProvider.deleteLogin(account.keycloakSub());
            return null;
        });
    }
}
