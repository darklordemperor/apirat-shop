package com.apirat.shop.user.application.usecase;

import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.application.port.UserAccountRepository.UserFilter;
import com.apirat.shop.user.application.port.UserAccountRepository.UserPage;
import com.apirat.shop.user.domain.exception.UserBlockedException;
import com.apirat.shop.user.domain.model.UserAccount;
import java.time.Clock;
import java.time.Instant;

/**
 * Synchronizes authenticated OIDC user identity into user_db and enforces block status.
 */
public class SyncCurrentUserUseCase {

    private final UserAccountRepository repository;
    private final Clock clock;

    public SyncCurrentUserUseCase(UserAccountRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public UserAccount syncAndVerifyActive(
            String keycloakSub,
            String username,
            String email,
            String displayName,
            boolean admin
    ) {
        Instant now = Instant.now(clock);
        UserAccount candidate = UserAccount.createNew(keycloakSub, username, email, displayName, now);
        UserAccount persisted = repository.upsertFromIdentity(candidate, admin)
                .orElseThrow(() -> new UserBlockedException(keycloakSub));
        if (persisted.blocked()) {
            throw new UserBlockedException(keycloakSub);
        }
        return persisted;
    }

    public UserPage searchUsers(UserFilter filter, int page, int size) {
        return repository.search(filter, Math.max(0, page), Math.clamp(size, 1, 100));
    }
}
