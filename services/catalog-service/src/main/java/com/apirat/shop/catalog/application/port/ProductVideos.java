package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.StoredVideo;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Which products use which videos of the {@link VideoStorage}. */
public interface ProductVideos {

    /** {@code video} is null for none. */
    void replace(UUID productId, StoredVideo video, Instant now);

    /** Empty for unknown videos and when an admin blocked the product or the seller. */
    Optional<StoredVideo> findVisible(UUID videoId);
}
