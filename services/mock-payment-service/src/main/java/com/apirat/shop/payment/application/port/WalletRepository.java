package com.apirat.shop.payment.application.port;

import com.apirat.shop.payment.domain.model.WalletAccount;
import com.apirat.shop.payment.domain.model.WalletEntry;
import com.apirat.shop.payment.domain.model.WalletKind;
import com.apirat.shop.payment.domain.model.WalletTransfer;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WalletRepository {

    record EntryPage(List<WalletEntry> items, int page, int size, long totalItems) {
    }

    /** Empty for somebody who never had money in it. */
    Optional<BigDecimal> findBalance(String ownerKeycloakSub, WalletKind kind);

    /** Newest first. */
    EntryPage findEntries(String ownerKeycloakSub, WalletKind kind, int page, int size);

    /** Those from one moment until just before another. Oldest first. */
    List<WalletEntry> findEntries(String ownerKeycloakSub, WalletKind kind, Instant from, Instant until, int limit);

    /** Locks the wallet until the transaction ends, and opens it first when there is none. */
    WalletAccount lock(String ownerKeycloakSub, WalletKind kind, Instant now);

    /** Stores the changed balance with the entry that explains it. */
    void save(WalletAccount changed, WalletEntry entry);

    Optional<WalletTransfer> findTransfer(UUID accountId, String idempotencyKey);

    void insertTransfer(UUID accountId, String idempotencyKey, WalletTransfer transfer);

    /** Wallets whose balance is not the sum of their entries. Reads the whole ledger. */
    int countMismatches();
}
