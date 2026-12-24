package com.apirat.shop.inventory.domain.model;

/** Why the units on hand changed. */
public enum MovementReason {
    /** The stock a new variant started with. */
    OPENED,
    /** Somebody of the shop entered another number. */
    COUNTED,
    SOLD,
    /** A paid order was cancelled before it was shipped. */
    CANCELLED,
    /** A customer sent units back that can be sold again. */
    RETURNED
}
