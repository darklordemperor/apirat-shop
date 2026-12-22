package com.apirat.shop.payment.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * One line of the ledger. {@code amount} is negative for money that goes out. {@code commission} was already taken
 * off a sale and is null for everything else.
 */
public record WalletEntry(
        WalletEntryKind kind,
        BigDecimal amount,
        BigDecimal balanceAfter,
        BigDecimal commission,
        UUID referenceId,
        Instant createdAt
) {
}
