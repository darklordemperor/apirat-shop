package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.BannerRepository;
import com.apirat.shop.catalog.domain.model.Banner;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcBannerRepository implements BannerRepository {

    private static final String SELECT = "SELECT id, title, link, starts_at, ends_at, picture_id FROM banners ";
    private static final String ORDER = " ORDER BY starts_at DESC, id";

    private final JdbcClient jdbcClient;
    private final UnusedPictures files;

    public JdbcBannerRepository(JdbcClient jdbcClient, UnusedPictures files) {
        this.jdbcClient = jdbcClient;
        this.files = files;
    }

    @Override
    public List<Banner> findAll() {
        return jdbcClient
                .sql(SELECT + ORDER)
                .query(JdbcBannerRepository::mapBanner)
                .list();
    }

    @Override
    public List<Banner> findRunning(Instant now, int limit) {
        return jdbcClient
                .sql(SELECT + """
                        WHERE picture_id IS NOT NULL AND starts_at <= :now AND (ends_at IS NULL OR ends_at > :now)
                        """ + ORDER + " LIMIT :limit")
                .param("now", JdbcTimestamps.toUtc(now))
                .param("limit", limit)
                .query(JdbcBannerRepository::mapBanner)
                .list();
    }

    @Override
    public Optional<Banner> findById(UUID id) {
        return jdbcClient
                .sql(SELECT + "WHERE id = :id")
                .param("id", id)
                .query(JdbcBannerRepository::mapBanner)
                .optional();
    }

    @Override
    public void save(Banner banner) {
        jdbcClient
                .sql("""
                        INSERT INTO banners (id, title, link, starts_at, ends_at)
                        VALUES (:id, :title, :link, :startsAt, :endsAt)
                        ON CONFLICT (id) DO UPDATE SET title = excluded.title, link = excluded.link,
                            starts_at = excluded.starts_at, ends_at = excluded.ends_at
                        """)
                .param("id", banner.id())
                .param("title", banner.title())
                .param("link", banner.link())
                .param("startsAt", JdbcTimestamps.toUtc(banner.startsAt()))
                .param(
                        "endsAt",
                        banner.endsAt() == null ? null : JdbcTimestamps.toUtc(banner.endsAt()),
                        Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void setPicture(UUID id, StoredPicture picture, Instant now) {
        release(id, now);
        files.use(picture.id());
        jdbcClient
                .sql("""
                        UPDATE banners SET picture_id = :picture, content_type = :contentType, has_small = :hasSmall
                        WHERE id = :id
                        """)
                .param("picture", picture.id())
                .param("contentType", picture.contentType())
                .param("hasSmall", picture.hasSmall())
                .param("id", id)
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(UUID id, Instant now) {
        release(id, now);
        jdbcClient.sql("DELETE FROM banners WHERE id = :id").param("id", id).update();
    }

    private void release(UUID id, Instant now) {
        files.release(
                jdbcClient
                        .sql("SELECT picture_id FROM banners WHERE id = :id AND picture_id IS NOT NULL FOR UPDATE")
                        .param("id", id)
                        .query(UUID.class)
                        .list(),
                now);
    }

    private static Banner mapBanner(ResultSet rs, int rowNum) throws SQLException {
        return new Banner(
                rs.getObject("id", UUID.class),
                rs.getString("title"),
                rs.getString("link"),
                JdbcTimestamps.instant(rs, "starts_at"),
                rs.getObject("ends_at") == null ? null : JdbcTimestamps.instant(rs, "ends_at"),
                rs.getObject("picture_id", UUID.class));
    }
}
