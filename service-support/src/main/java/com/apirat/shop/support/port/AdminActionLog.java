package com.apirat.shop.support.port;

import java.time.Instant;
import java.util.UUID;

/**
 * Remembers what admins did. It must be called in the transaction of the change itself, so that neither exists
 * without the other. Entries are never changed or deleted.
 */
public interface AdminActionLog {

    /** {@code reason} is null when the action needs none. */
    void append(Admin admin, String action, Target target, String reason, Instant at);

    /** The name is stored as it was at that time. */
    record Admin(String keycloakSub, String name) {
    }

    /** The name is stored too, because the target may be renamed or deleted later. */
    record Target(UUID id, String name) {
    }
}
