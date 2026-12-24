package com.apirat.shop.payment.application.usecase;

import com.apirat.shop.payment.application.port.WalletRepository;
import com.apirat.shop.payment.domain.model.WalletAccount;
import com.apirat.shop.payment.domain.model.WalletEntry;
import com.apirat.shop.payment.domain.model.WalletEntryKind;
import com.apirat.shop.payment.domain.model.WalletKind;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * The only way to change a balance. Runs in the transaction of the caller, who locks a payment before a wallet,
 * never the other way round.
 */
public class WalletLedger {

    private final WalletRepository wallets;

    public WalletLedger(WalletRepository wallets) {
        this.wallets = wallets;
    }

    void addToCustomer(String customerSub, WalletEntryKind kind, UUID referenceId, BigDecimal amount, Instant now) {
        if (amount.signum() != 0) {
            add(wallets.lock(customerSub, WalletKind.CUSTOMER, now), kind, referenceId, amount, null, now);
        }
    }

    /** Returns false, and takes nothing, when there is not enough money. */
    boolean takeFromCustomer(String customerSub, UUID referenceId, BigDecimal amount, Instant now) {
        WalletAccount locked = wallets.lock(customerSub, WalletKind.CUSTOMER, now);
        if (locked.balance().compareTo(amount) < 0) {
            return false;
        }
        add(locked, WalletEntryKind.PAYMENT, referenceId, amount.negate(), null, now);
        return true;
    }

    WalletAccount add(
            WalletAccount locked,
            WalletEntryKind kind,
            UUID referenceId,
            BigDecimal amount,
            BigDecimal commission,
            Instant now
    ) {
        WalletAccount changed = locked.add(amount);
        wallets.save(changed, new WalletEntry(kind, amount, changed.balance(), commission, referenceId, now));
        return changed;
    }
}
