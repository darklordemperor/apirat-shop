package com.apirat.shop.payment.domain.model;

import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import java.math.BigDecimal;
import java.util.UUID;

/** The balance of one wallet. It changes only together with an entry in the ledger. */
public record WalletAccount(UUID id, BigDecimal balance) {

    /** @throws BusinessConflictException when more would go out than there is */
    public WalletAccount add(BigDecimal amount) {
        BigDecimal changed = balance.add(amount);
        if (changed.signum() < 0) {
            throw new BusinessConflictException("wallet-insufficient", "The wallet does not hold enough money");
        }
        return new WalletAccount(id, changed);
    }
}
