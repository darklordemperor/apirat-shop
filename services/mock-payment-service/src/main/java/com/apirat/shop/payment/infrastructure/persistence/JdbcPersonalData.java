package com.apirat.shop.payment.infrastructure.persistence;

import com.apirat.shop.support.port.PersonalData;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Payments and wallets carry no name, only the id of an account. */
@Repository
public class JdbcPersonalData implements PersonalData {

    private static final String EXPORT = """
            SELECT json_build_object(
                'payments', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT checkout_id, amount, status, from_wallet, refunded_amount, created_at
                    FROM payments WHERE customer_keycloak_sub = :sub ORDER BY created_at
                ) t),
                'wallet', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT a.kind AS wallet, e.kind, e.amount, e.balance_after, e.commission, e.created_at
                    FROM wallet_entries e JOIN wallet_accounts a ON a.id = e.account_id
                    WHERE a.owner_keycloak_sub = :sub ORDER BY e.id
                ) t)
            )::text
            """;

    private final JdbcClient jdbcClient;

    public JdbcPersonalData(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public String export(String keycloakSub) {
        return jdbcClient
                .sql(EXPORT)
                .param("sub", keycloakSub)
                .query(String.class)
                .single();
    }

    /** The ledger stays as it is: without the account, nobody can tell any more whose money it was. */
    @Override
    public void erase(String keycloakSub) {
        // Nothing to do
    }
}
