package com.apirat.shop.catalog.domain.model;

public enum MallApplicationStatus {
    PENDING,
    APPROVED,
    REJECTED,
    /** Was approved, then removed from Apirat Mall by an admin. */
    REVOKED
}
