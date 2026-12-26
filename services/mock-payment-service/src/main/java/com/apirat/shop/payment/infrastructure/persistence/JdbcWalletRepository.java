package com.apirat.shop.payment.infrastructure.persistence;

import com.apirat.shop.payment.application.port.WalletRepository;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import com.apirat.shop.payment.domain.model.WalletAccount;
import com.apirat.shop.payment.domain.model.WalletEntry;
import com.apirat.shop.payment.domain.model.WalletEntryKind;
import com.apirat.shop.payment.domain.model.WalletKind;
import com.apirat.shop.payment.domain.model.WalletTransfer;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcWalletRepository implements WalletRepository {

    private static final String SELECT_ENTRIES =
            "SELECT e.kind, e.amount, e.balance_after, e.commission, e.reference_id, e.created_at ";
    private static final String ENTRIES_OF_OWNER = """
             FROM wallet_entries e JOIN wallet_accounts a ON a.id = e.account_id
            WHERE a.owner_keycloak_sub = :sub AND a.kind = :kind
            """;

    private final JdbcClient jdbcClient;

    public JdbcWalletRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Optional<BigDecimal> findBalance(String ownerKeycloakSub, WalletKind kind) {
        return jdbcClient
                .sql("SELECT balance FROM wallet_accounts WHERE owner_keycloak_sub = :sub AND kind = :kind")
                .param("sub", ownerKeycloakSub)
                .param("kind", kind.name())
                .query(BigDecimal.class)
                .optional();
    }

    @Override
    public EntryPage findEntries(String ownerKeycloakSub, WalletKind kind, int page, int size) {
        long total = jdbcClient
                .sql("SELECT count(*)" + ENTRIES_OF_OWNER)
                .param("sub", ownerKeycloakSub)
                .param("kind", kind.name())
                .query(Long.class)
                .single();
        var items = jdbcClient
                .sql(SELECT_ENTRIES + ENTRIES_OF_OWNER + " ORDER BY e.id DESC LIMIT :size OFFSET :offset")
                .param("sub", ownerKeycloakSub)
                .param("kind", kind.name())
                .param("size", size)
                .param("offset", (long) page * size)
                .query(JdbcWalletRepository::mapEntry)
                .list();
        return new EntryPage(items, page, size, total);
    }

    @Override
    public List<WalletEntry> findEntries(
            String ownerKeycloakSub, WalletKind kind, Instant from, Instant until, int limit) {
        return jdbcClient
                .sql(SELECT_ENTRIES + ENTRIES_OF_OWNER
                        + " AND e.created_at >= :from AND e.created_at < :until ORDER BY e.id LIMIT :limit")
                .param("sub", ownerKeycloakSub)
                .param("kind", kind.name())
                .param("from", JdbcTimestamps.toUtc(from))
                .param("until", JdbcTimestamps.toUtc(until))
                .param("limit", limit)
                .query(JdbcWalletRepository::mapEntry)
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public WalletAccount lock(String ownerKeycloakSub, WalletKind kind, Instant now) {
        jdbcClient
                .sql("""
                        INSERT INTO wallet_accounts (id, owner_keycloak_sub, kind, balance, created_at)
                        VALUES (:id, :sub, :kind, 0, :now)
                        ON CONFLICT (owner_keycloak_sub, kind) DO NOTHING
                        """)
                .param("id", UUID.randomUUID())
                .param("sub", ownerKeycloakSub)
                .param("kind", kind.name())
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
        return jdbcClient
                .sql("""
                        SELECT id, balance FROM wallet_accounts
                        WHERE owner_keycloak_sub = :sub AND kind = :kind FOR UPDATE
                        """)
                .param("sub", ownerKeycloakSub)
                .param("kind", kind.name())
                .query((rs, rowNum) -> new WalletAccount(rs.getObject("id", UUID.class), rs.getBigDecimal("balance")))
                .single();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(WalletAccount changed, WalletEntry entry) {
        jdbcClient
                .sql("UPDATE wallet_accounts SET balance = :balance WHERE id = :id")
                .param("balance", changed.balance())
                .param("id", changed.id())
                .update();
        jdbcClient
                .sql("""
                        INSERT INTO wallet_entries
                            (account_id, kind, amount, balance_after, commission, reference_id, created_at)
                        VALUES (:accountId, :kind, :amount, :balanceAfter, CAST(:commission AS NUMERIC), :referenceId,
                                :createdAt)
                        """)
                .param("accountId", changed.id())
                .param("kind", entry.kind().name())
                .param("amount", entry.amount())
                .param("balanceAfter", entry.balanceAfter())
                .param("commission", entry.commission())
                .param("referenceId", entry.referenceId())
                .param("createdAt", JdbcTimestamps.toUtc(entry.createdAt()))
                .update();
    }

    @Override
    public Optional<WalletTransfer> findTransfer(UUID accountId, String idempotencyKey) {
        return jdbcClient
                .sql("""
                        SELECT id, kind, amount, outcome, created_at FROM wallet_transfers
                        WHERE account_id = :accountId AND idempotency_key = :key
                        """)
                .param("accountId", accountId)
                .param("key", idempotencyKey)
                .query((rs, rowNum) -> new WalletTransfer(
                        rs.getObject("id", UUID.class),
                        WalletEntryKind.valueOf(rs.getString("kind")),
                        rs.getBigDecimal("amount"),
                        SimulatedOutcome.valueOf(rs.getString("outcome")),
                        JdbcTimestamps.instant(rs, "created_at")))
                .optional();
    }

    @Override
    public void insertTransfer(UUID accountId, String idempotencyKey, WalletTransfer transfer) {
        jdbcClient
                .sql("""
                        INSERT INTO wallet_transfers
                            (id, account_id, idempotency_key, kind, amount, outcome, created_at)
                        VALUES (:id, :accountId, :key, :kind, :amount, :outcome, :createdAt)
                        """)
                .param("id", transfer.id())
                .param("accountId", accountId)
                .param("key", idempotencyKey)
                .param("kind", transfer.kind().name())
                .param("amount", transfer.amount())
                .param("outcome", transfer.outcome().name())
                .param("createdAt", JdbcTimestamps.toUtc(transfer.createdAt()))
                .update();
    }

    @Override
    public int countMismatches() {
        return jdbcClient.sql("""
                        SELECT count(*) FROM wallet_accounts a
                        LEFT JOIN (
                            SELECT account_id, sum(amount) AS total FROM wallet_entries GROUP BY account_id
                        ) e ON e.account_id = a.id
                        WHERE a.balance <> coalesce(e.total, 0)
                        """).query(Integer.class).single();
    }

    private static WalletEntry mapEntry(ResultSet rs, int rowNum) throws SQLException {
        return new WalletEntry(
                WalletEntryKind.valueOf(rs.getString("kind")),
                rs.getBigDecimal("amount"),
                rs.getBigDecimal("balance_after"),
                rs.getBigDecimal("commission"),
                rs.getObject("reference_id", UUID.class),
                JdbcTimestamps.instant(rs, "created_at"));
    }
}
