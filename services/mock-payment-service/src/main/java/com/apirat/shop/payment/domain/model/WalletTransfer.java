package com.apirat.shop.payment.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A request to move money between a wallet and the simulated bank. Only a successful one changes the balance. */
public record WalletTransfer(
        UUID id,
        WalletEntryKind kind,
        BigDecimal amount,
        SimulatedOutcome outcome,
        Instant createdAt
) {
}
