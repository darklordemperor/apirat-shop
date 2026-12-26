package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Pictures whose files can be deleted from the storage: nothing uses them any more, or not yet. */
@Repository
public class UnusedPictures {

    private final JdbcClient jdbcClient;

    public UnusedPictures(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Before the file is sent to the storage. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void announce(UUID pictureId, Instant deleteAfter) {
        insert(List.of(pictureId), deleteAfter);
    }

    /** From now on something in the database refers to the picture. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void use(UUID pictureId) {
        int announced = jdbcClient
                .sql("DELETE FROM unused_pictures WHERE picture_id = :id")
                .param("id", pictureId)
                .update();
        if (announced == 0) {
            throw new IllegalStateException("The file of picture %s is gone already".formatted(pictureId));
        }
    }

    /** Nothing refers to the pictures any more. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(Collection<UUID> pictureIds, Instant now) {
        insert(pictureIds, now);
    }

    @Transactional(readOnly = true)
    public List<UUID> findDue(Instant now, int limit) {
        return jdbcClient
                .sql("""
                        SELECT picture_id FROM unused_pictures WHERE delete_after <= :now ORDER BY delete_after LIMIT :limit
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    public void forget(UUID pictureId) {
        jdbcClient
                .sql("DELETE FROM unused_pictures WHERE picture_id = :id")
                .param("id", pictureId)
                .update();
    }

    private void insert(Collection<UUID> pictureIds, Instant deleteAfter) {
        if (!pictureIds.isEmpty()) {
            jdbcClient
                    .sql("""
                            INSERT INTO unused_pictures (picture_id, delete_after)
                            SELECT id, :deleteAfter FROM unnest(:ids) AS id
                            """)
                    .param("ids", pictureIds.toArray(UUID[]::new))
                    .param("deleteAfter", JdbcTimestamps.toUtc(deleteAfter))
                    .update();
        }
    }
}
