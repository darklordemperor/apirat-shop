package com.apirat.shop.catalog.application.port;

import java.time.Instant;

/** For the first page of the admins. */
public interface PlatformCounts {

    Counts count(Instant newSince);

    /** {@code products} can be bought by customers; the last three wait for an admin. */
    record Counts(int shops, int newShops, int products, int mallApplications, int contentReports, int chatReports) {}
}
