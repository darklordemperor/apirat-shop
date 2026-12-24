package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.MessageSettings;
import com.apirat.shop.user.domain.model.UserAccount;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserAccountRepository {

    Optional<UserAccount> findByKeycloakSub(String keycloakSub);

    /** In any case. Empty when the account is blocked or deleted. */
    Optional<UserAccount> findActiveByUsername(String username);

    /** Locks the row until the current transaction ends, serializing block and approval decisions. */
    Optional<UserAccount> findByIdForUpdate(UUID id);

    /**
     * {@code admin} is only remembered to know whom to tell when an admin is needed. Empty when the account was deleted.
     */
    Optional<UserAccount> upsertFromIdentity(UserAccount candidate, boolean admin);

    /** The Keycloak subjects of everybody whose last login was one of an admin. */
    List<String> findAdmins();

    UserAccount updateBlocked(UUID id, boolean blocked, Instant updatedAt);

    MessageSettings findMessageSettings(UUID id);

    void updateMessageSettings(UUID id, MessageSettings settings);

    /** Newest first. */
    UserPage search(UserFilter filter, int page, int size);

    /** Null fields match everyone. {@code text} is part of the username, the display name or the email. */
    record UserFilter(String text, Boolean blocked) {

        public UserFilter {
            text = text == null || text.isBlank() ? null : text.strip();
        }
    }

    record UserPage(List<UserAccount> items, int page, int size, long totalItems) {
    }
}
