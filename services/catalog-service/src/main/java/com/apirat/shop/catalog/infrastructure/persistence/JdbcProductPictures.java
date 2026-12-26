package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ProductPictures;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.List;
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
    private final UnusedPictures files;

    public JdbcProductPictures(JdbcClient jdbcClient, UnusedPictures files) {
        this.jdbcClient = jdbcClient;
        this.files = files;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void replace(UUID productId, StoredPicture picture, String url, Instant now) {
        // Also locks the product, so uploads for the same product run one after the other
        setUrl(productId, url, now);
        insert(productId, picture, Use.PRODUCT, now);
        files.release(
                jdbcClient
                        .sql("""
                        DELETE FROM product_pictures WHERE id IN (
                            SELECT id FROM product_pictures WHERE product_id = :productId AND NOT for_option AND NOT in_gallery
                            ORDER BY created_at DESC, id OFFSET :kept)
                        RETURNING id
                        """)
                        .param("productId", productId)
                        .param("kept", KEPT_PER_PRODUCT)
                        .query(UUID.class)
                        .list(),
                now);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void replaceForOption(UUID productId, String optionValue, StoredPicture picture, String url, Instant now) {
        touch(productId, now);
        insert(productId, picture, Use.OPTION, now);
        jdbcClient
                .sql("""
                        INSERT INTO product_option_pictures (product_id, option_value, image_url)
                        VALUES (:productId, :optionValue, :url)
                        ON CONFLICT (product_id, option_value) DO UPDATE SET image_url = EXCLUDED.image_url
                        """)
                .param("productId", productId)
                .param("optionValue", optionValue)
                .param("url", url)
                .update();
        // The address of a picture ends with its id
        files.release(
                jdbcClient
                        .sql("""
                        DELETE FROM product_pictures WHERE id IN (
                            SELECT i.id FROM product_pictures i
                            WHERE i.product_id = :productId AND i.for_option AND NOT EXISTS (
                                SELECT 1 FROM product_option_pictures o
                                WHERE o.product_id = i.product_id AND right(o.image_url, 36) = CAST(i.id AS TEXT))
                            ORDER BY i.created_at DESC, i.id OFFSET :kept)
                        RETURNING id
                        """)
                        .param("productId", productId)
                        .param("kept", KEPT_OLD_OPTION_PICTURES)
                        .query(UUID.class)
                        .list(),
                now);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeForOption(UUID productId, String optionValue, Instant now) {
        touch(productId, now);
        jdbcClient
                .sql("DELETE FROM product_option_pictures WHERE product_id = :id AND option_value = :value")
                .param("id", productId)
                .param("value", optionValue)
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean addToGallery(UUID productId, StoredPicture picture, int max, Instant now) {
        touch(productId, now);
        long existing = jdbcClient
                .sql("SELECT count(*) FROM product_pictures WHERE product_id = :id AND in_gallery")
                .param("id", productId)
                .query(Long.class)
                .single();
        if (existing >= max) {
            return false;
        }
        insert(productId, picture, Use.GALLERY, now);
        return true;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean removeFromGallery(UUID productId, UUID pictureId, Instant now) {
        touch(productId, now);
        List<UUID> removed = jdbcClient
                .sql("""
                        DELETE FROM product_pictures WHERE id = :id AND product_id = :productId AND in_gallery RETURNING id
                        """)
                .param("id", pictureId)
                .param("productId", productId)
                .query(UUID.class)
                .list();
        files.release(removed, now);
        return !removed.isEmpty();
    }

    @Override
    public void remove(UUID productId, Instant now) {
        setUrl(productId, null, now);
    }

    @Override
    public Optional<StoredPicture> findVisible(UUID pictureId) {
        // Deleted and hidden products stay visible: orders still show them
        return jdbcClient
                .sql("""
                        SELECT i.id, i.content_type, i.has_small
                        FROM (
                            SELECT id, product_id, content_type, has_small FROM product_pictures WHERE id = :id
                            UNION ALL
                            SELECT r.id, v.product_id, r.content_type, r.has_small
                            FROM review_pictures r JOIN reviews v ON v.id = r.review_id WHERE r.id = :id
                        ) i
                        JOIN products p ON p.id = i.product_id
                        JOIN shops s ON s.id = p.shop_id
                        WHERE NOT p.blocked AND NOT s.seller_blocked
                        UNION ALL
                        SELECT c.picture_id, c.content_type, c.has_small
                        FROM shop_covers c JOIN shops s ON s.id = c.shop_id
                        WHERE c.picture_id = :id AND NOT s.seller_blocked
                        UNION ALL
                        SELECT picture_id, content_type, has_small FROM banners WHERE picture_id = :id
                        """)
                .param("id", pictureId)
                .query(StoredPicture.class)
                .optional();
    }

    private enum Use {
        PRODUCT,
        OPTION,
        GALLERY
    }

    private void insert(UUID productId, StoredPicture picture, Use use, Instant now) {
        files.use(picture.id());
        jdbcClient
                .sql("""
                        INSERT INTO product_pictures
                            (id, product_id, content_type, has_small, for_option, in_gallery, created_at)
                        VALUES (:id, :productId, :contentType, :hasSmall, :forOption, :inGallery, :now)
                        """)
                .param("id", picture.id())
                .param("productId", productId)
                .param("contentType", picture.contentType())
                .param("hasSmall", picture.hasSmall())
                .param("forOption", use == Use.OPTION)
                .param("inGallery", use == Use.GALLERY)
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
    }

    /** Locks the product, so changes of its pictures run one after the other. */
    private void touch(UUID productId, Instant now) {
        jdbcClient
                .sql("UPDATE products SET updated_at = :now WHERE id = :id")
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", productId)
                .update();
    }

    /** Does not change the version: an open product form stays valid. */
    private void setUrl(UUID productId, String url, Instant now) {
        jdbcClient
                .sql("UPDATE products SET image_url = :url, updated_at = :now WHERE id = :id")
                .param("url", url)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", productId)
                .update();
    }
}
