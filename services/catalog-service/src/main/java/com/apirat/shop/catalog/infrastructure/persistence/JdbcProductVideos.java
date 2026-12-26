package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ProductVideos;
import com.apirat.shop.catalog.domain.model.StoredVideo;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcProductVideos implements ProductVideos {

    private final JdbcClient jdbcClient;
    private final UnusedPictures files;

    public JdbcProductVideos(JdbcClient jdbcClient, UnusedPictures files) {
        this.jdbcClient = jdbcClient;
        this.files = files;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void replace(UUID productId, StoredVideo video, Instant now) {
        // So that two changes of the same product run one after the other
        jdbcClient
                .sql("SELECT 1 FROM products WHERE id = :id FOR NO KEY UPDATE")
                .param("id", productId)
                .query(Integer.class)
                .single();
        files.release(
                jdbcClient
                        .sql("DELETE FROM product_videos WHERE product_id = :id RETURNING video_id")
                        .param("id", productId)
                        .query(UUID.class)
                        .list(),
                now);
        if (video != null) {
            files.use(video.id());
            jdbcClient
                    .sql("""
                            INSERT INTO product_videos (product_id, video_id, content_type, bytes)
                            VALUES (:productId, :id, :contentType, :bytes)
                            """)
                    .param("productId", productId)
                    .param("id", video.id())
                    .param("contentType", video.contentType())
                    .param("bytes", video.bytes())
                    .update();
        }
    }

    @Override
    public Optional<StoredVideo> findVisible(UUID videoId) {
        return jdbcClient.sql("""
                        SELECT v.video_id AS id, v.content_type, v.bytes
                        FROM product_videos v
                        JOIN products p ON p.id = v.product_id
                        JOIN shops s ON s.id = p.shop_id
                        WHERE v.video_id = :id AND NOT p.blocked AND NOT s.seller_blocked AND p.deleted_at IS NULL
                        """).param("id", videoId).query(StoredVideo.class).optional();
    }
}
