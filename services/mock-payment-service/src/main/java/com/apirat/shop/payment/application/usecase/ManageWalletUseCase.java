package com.apirat.shop.payment.application.usecase;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.payment.application.port.WalletRepository;
import com.apirat.shop.payment.application.port.WalletRepository.EntryPage;
import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import com.apirat.shop.payment.domain.model.WalletAccount;
import com.apirat.shop.payment.domain.model.WalletEntry;
import com.apirat.shop.payment.domain.model.WalletEntryKind;
import com.apirat.shop.payment.domain.model.WalletKind;
import com.apirat.shop.payment.domain.model.WalletTransfer;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Simulated money of customers and sellers. No bank is involved. */
public class ManageWalletUseCase {

    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_IN_REPORT = 10_000;
    /** As in the reports of order-service: a day ends at midnight in Thailand. */
    private static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");

    private final WalletRepository wallets;
    private final WalletLedger ledger;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageWalletUseCase(
            WalletRepository wallets,
            WalletLedger ledger,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock) {
        this.wallets = wallets;
        this.ledger = ledger;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    public BigDecimal getBalance(String ownerSub, WalletKind kind) {
        return wallets.findBalance(ownerSub, kind).orElse(BigDecimal.ZERO);
    }

    public EntryPage listEntries(String ownerSub, WalletKind kind, int page, int size) {
        return wallets.findEntries(ownerSub, kind, Math.max(0, page), Math.clamp(size, 1, MAX_PAGE_SIZE));
    }

    /** Everything from the first to the last of these days, for a file. */
    public List<WalletEntry> listEntries(String ownerSub, WalletKind kind, LocalDate from, LocalDate to) {
        List<WalletEntry> entries = wallets.findEntries(
                ownerSub,
                kind,
                from.atStartOfDay(ZONE).toInstant(),
                to.plusDays(1).atStartOfDay(ZONE).toInstant(),
                MAX_IN_REPORT + 1);
        if (entries.size() > MAX_IN_REPORT) {
            throw new BusinessConflictException("report-too-large", "Choose a shorter period");
        }
        return entries;
    }

    public WalletTransfer topUp(
            String customerSub, String idempotencyKey, BigDecimal amount, SimulatedOutcome outcome) {
        return transfer(customerSub, WalletKind.CUSTOMER, idempotencyKey, WalletEntryKind.TOP_UP, amount, outcome);
    }

    /** Refused without enough money, whatever the bank would have answered. */
    public WalletTransfer withdraw(
            String sellerSub, String idempotencyKey, BigDecimal amount, SimulatedOutcome outcome) {
        return transfer(sellerSub, WalletKind.SELLER, idempotencyKey, WalletEntryKind.WITHDRAWAL, amount, outcome);
    }

    public void onOrderCompleted(UUID eventId, OrderCompletedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, OrderCompletedEvent.TOPIC, now)
                    && event.sellerAmount().signum() > 0) {
                WalletAccount seller = wallets.lock(event.sellerKeycloakSub(), WalletKind.SELLER, now);
                ledger.add(
                        seller, WalletEntryKind.SALE, event.orderId(), event.sellerAmount(), event.commission(), now);
            }
            return null;
        });
    }

    /** Who deletes an account with money in the wallet agreed to lose it. */
    public void onAccountDeleted(UUID eventId, AccountDeletedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, AccountDeletedEvent.TOPIC, now)) {
                WalletAccount wallet = wallets.lock(event.keycloakSub(), WalletKind.CUSTOMER, now);
                if (wallet.balance().signum() > 0) {
                    ledger.add(
                            wallet,
                            WalletEntryKind.FORFEITED,
                            event.userId(),
                            wallet.balance().negate(),
                            null,
                            now);
                }
            }
            return null;
        });
    }

    private WalletTransfer transfer(
            String ownerSub,
            WalletKind wallet,
            String idempotencyKey,
            WalletEntryKind kind,
            BigDecimal amount,
            SimulatedOutcome outcome) {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            WalletAccount account = wallets.lock(ownerSub, wallet, now);
            Optional<WalletTransfer> previous = wallets.findTransfer(account.id(), idempotencyKey);
            if (previous.isPresent()) {
                if (previous.get().amount().compareTo(amount) != 0
                        || previous.get().outcome() != outcome) {
                    throw new BusinessConflictException(
                            "key-reused", "Idempotency-Key was already used for a different request");
                }
                return previous.get();
            }

            WalletTransfer transfer = new WalletTransfer(UUID.randomUUID(), kind, amount, outcome, now);
            BigDecimal change = kind == WalletEntryKind.WITHDRAWAL ? amount.negate() : amount;
            account.add(change);
            wallets.insertTransfer(account.id(), idempotencyKey, transfer);
            if (outcome == SimulatedOutcome.SUCCESS) {
                ledger.add(account, kind, transfer.id(), change, null, now);
            }
            return transfer;
        });
    }
}
