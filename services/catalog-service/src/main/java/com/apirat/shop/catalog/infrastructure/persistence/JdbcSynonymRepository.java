package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.SynonymRepository;
import com.apirat.shop.catalog.domain.model.SynonymGroup;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcSynonymRepository implements SynonymRepository {

    private final JdbcClient jdbcClient;

    public JdbcSynonymRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<SynonymGroup> findAll() {
        return jdbcClient
                .sql("SELECT id, words FROM search_synonyms ORDER BY words, id")
                .query(JdbcSynonymRepository::mapGroup)
                .list();
    }

    /** The groups with a word that is somewhere in the text, which is in small letters. */
    List<SynonymGroup> findIn(String text) {
        return jdbcClient
                .sql("""
                        SELECT id, words FROM search_synonyms
                        WHERE EXISTS (SELECT 1 FROM unnest(words) word WHERE position(word IN :text) > 0)
                        ORDER BY words, id
                        """)
                .param("text", text)
                .query(JdbcSynonymRepository::mapGroup)
                .list();
    }

    @Override
    public Optional<SynonymGroup> findById(UUID id) {
        return jdbcClient
                .sql("SELECT id, words FROM search_synonyms WHERE id = :id")
                .param("id", id)
                .query(JdbcSynonymRepository::mapGroup)
                .optional();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock() {
        jdbcClient.sql("LOCK TABLE search_synonyms IN SHARE ROW EXCLUSIVE MODE").update();
    }

    @Override
    public boolean isTaken(SynonymGroup group) {
        return jdbcClient
                .sql(
                        "SELECT EXISTS (SELECT 1 FROM search_synonyms WHERE words && CAST(:words AS TEXT[]) AND id <> :id)")
                .param("words", group.words().toArray(String[]::new))
                .param("id", group.id())
                .query(Boolean.class)
                .single();
    }

    @Override
    public void save(SynonymGroup group) {
        jdbcClient
                .sql("""
                        INSERT INTO search_synonyms (id, words) VALUES (:id, CAST(:words AS TEXT[]))
                        ON CONFLICT (id) DO UPDATE SET words = excluded.words
                        """)
                .param("id", group.id())
                .param("words", group.words().toArray(String[]::new))
                .update();
    }

    @Override
    public void delete(UUID id) {
        jdbcClient
                .sql("DELETE FROM search_synonyms WHERE id = :id")
                .param("id", id)
                .update();
    }

    private static SynonymGroup mapGroup(ResultSet rs, int rowNum) throws SQLException {
        return new SynonymGroup(rs.getObject("id", UUID.class), List.of((String[])
                rs.getArray("words").getArray()));
    }
}
