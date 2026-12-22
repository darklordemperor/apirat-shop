package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ProductPictures;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcProductPictures implements ProductPictures {

    private static final int KEPT_PER_PRODUCT = 5;
    private static final int KEPT_OLD_OPTION_PICTURES = 5;

    private final JdbcClient jdbcClient;

    public JdbcProductPictures(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void replace(UUID productId, UUID pictureId, String url, PictureFile file, Instant now) {
        // Also locks the product, so uploads for the same product run one after the other
        setUrl(productId, url, now);
        insert(productId, pictureId, file, false, now);
        jdbcClient.sql("""
                        DELETE FROM product_pictures WHERE id IN (
                            SELECT id FROM product_pictures WHERE product_id = :productId AND NOT for_option
                            ORDER BY created_at DESC, id OFFSET :kept)
                        """)
                .param("productId", productId)
                .param("kept", KEPT_PER_PRODUCT)
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void replaceForOption(
            UUID productId, String optionValue, UUID pictureId, String url, PictureFile file, Instant now) {
        touch(productId, now);
        insert(productId, pictureId, file, true, now);
        jdbcClient.sql("""
                        INSERT INTO product_option_pictures (product_id, option_value, image_url)
                        VALUES (:productId, :optionValue, :url)
                        ON CONFLICT (product_id, option_value) DO UPDATE SET image_url = EXCLUDED.image_url
                        """)
                .param("productId", productId)
                .param("optionValue", optionValue)
                .param("url", url)
                .update();
        // The address of a picture ends with its id
        jdbcClient.sql("""
                        DELETE FROM product_pictures WHERE id IN (
                            SELECT i.id FROM product_pictures i
                            WHERE i.product_id = :productId AND i.for_option AND NOT EXISTS (
                                SELECT 1 FROM product_option_pictures o
                                WHERE o.product_id = i.product_id AND right(o.image_url, 36) = CAST(i.id AS TEXT))
                            ORDER BY i.created_at DESC, i.id OFFSET :kept)
                        """)
                .param("productId", productId)
                .param("kept", KEPT_OLD_OPTION_PICTURES)
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeForOption(UUID productId, String optionValue, Instant now) {
        touch(productId, now);
        jdbcClient.sql("DELETE FROM product_option_pictures WHERE product_id = :id AND option_value = :value")
                .param("id", productId)
                .param("value", optionValue)
                .update();
    }

    @Override
    public void remove(UUID productId, Instant now) {
        setUrl(productId, null, now);
    }

    @Override
    public Optional<PictureFile> findVisible(UUID pictureId) {
        // Deleted products stay visible: orders still show them
        return jdbcClient.sql("""
                        SELECT i.content_type, i.content
                        FROM product_pictures i
                        JOIN products p ON p.id = i.product_id
                        JOIN shops s ON s.id = p.shop_id
                        WHERE i.id = :id AND NOT p.blocked AND NOT s.seller_blocked
                        """)
                .param("id", pictureId)
                .query((rs, rowNum) -> PictureFile.stored(rs.getString("content_type"), rs.getBytes("content")))
                .optional();
    }

    private void insert(UUID productId, UUID pictureId, PictureFile file, boolean forOption, Instant now) {
        jdbcClient.sql("""
                        INSERT INTO product_pictures (id, product_id, content_type, content, for_option, created_at)
                        VALUES (:id, :productId, :contentType, :content, :forOption, :now)
                        """)
                .param("id", pictureId)
                .param("productId", productId)
                .param("contentType", file.contentType())
                .param("content", file.content())
                .param("forOption", forOption)
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
    }

    /** Locks the product, so changes of its pictures run one after the other. */
    private void touch(UUID productId, Instant now) {
        jdbcClient.sql("UPDATE products SET updated_at = :now WHERE id = :id")
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", productId)
                .update();
    }

    /** Does not change the version: an open product form stays valid. */
    private void setUrl(UUID productId, String url, Instant now) {
        jdbcClient.sql("UPDATE products SET image_url = :url, updated_at = :now WHERE id = :id")
                .param("url", url)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", productId)
                .update();
    }
}
