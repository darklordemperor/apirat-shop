package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.Banner;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BannerRepository {

    /** What started last comes first. */
    List<Banner> findAll();

    /** Those with a picture that customers see now, in the same order. */
    List<Banner> findRunning(Instant now, int limit);

    Optional<Banner> findById(UUID id);

    /** Everything except the picture. */
    void save(Banner banner);

    void setPicture(UUID id, StoredPicture picture, Instant now);

    void delete(UUID id, Instant now);
}
