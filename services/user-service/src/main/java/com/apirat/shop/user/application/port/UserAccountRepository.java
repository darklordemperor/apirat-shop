package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.UserAccount;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserAccountRepository {

    Optional<UserAccount> findByKeycloakSub(String keycloakSub);

    /** Locks the row until the current transaction ends, serializing block and approval decisions. */
    Optional<UserAccount> findByIdForUpdate(UUID id);

    UserAccount upsertFromIdentity(UserAccount candidate);

    UserAccount updateBlocked(UUID id, boolean blocked, Instant updatedAt);

    List<UserAccount> findAll(int limit, int offset);
}
