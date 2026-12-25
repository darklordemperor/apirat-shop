package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.user.infrastructure.push.PushKeyStore;
import java.security.KeyPair;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPushKeyStore implements PushKeyStore {

    private final JdbcClient jdbcClient;

    public JdbcPushKeyStore(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public StoredKeys keepFirst(KeyPair candidate) {
        jdbcClient
                .sql("""
                        INSERT INTO push_key (private_key, public_key) VALUES (:private, :public)
                        ON CONFLICT DO NOTHING
                        """)
                .param("private", candidate.getPrivate().getEncoded())
                .param("public", candidate.getPublic().getEncoded())
                .update();
        return jdbcClient
                .sql("SELECT private_key, public_key FROM push_key")
                .query((rs, rowNum) -> new StoredKeys(rs.getBytes("private_key"), rs.getBytes("public_key")))
                .single();
    }
}
