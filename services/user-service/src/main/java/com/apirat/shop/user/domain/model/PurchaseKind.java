package com.apirat.shop.user.domain.model;

public enum PurchaseKind {
    /** The customer has no membership; it starts when paid. */
    START,
    /** The running term moves to a higher tier at once and keeps its end. */
    UPGRADE,
    /** The same or a lower tier, starting when the running term ends. */
    NEXT_TERM
}
