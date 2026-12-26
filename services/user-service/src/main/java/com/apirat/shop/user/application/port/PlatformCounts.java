package com.apirat.shop.user.application.port;

import java.time.Instant;

/** For the first page of the admins. */
public interface PlatformCounts {

    Counts count(Instant newSince);

    /** Without deleted accounts. The last one waits for an admin. */
    record Counts(int users, int newUsers, int sellerApplications) {}
}
