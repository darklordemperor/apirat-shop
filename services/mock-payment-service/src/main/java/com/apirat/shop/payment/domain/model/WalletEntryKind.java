package com.apirat.shop.payment.domain.model;

public enum WalletEntryKind {
    TOP_UP,
    PAYMENT,
    REFUND,
    SALE,
    WITHDRAWAL,
    /** What was left when the owner deleted the account. */
    FORFEITED
}
