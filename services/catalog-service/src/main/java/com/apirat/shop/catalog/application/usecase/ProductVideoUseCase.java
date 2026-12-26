package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductVideos;
import com.apirat.shop.catalog.application.port.VideoStorage;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.StoredVideo;
import com.apirat.shop.catalog.domain.model.VideoFile;
import com.apirat.shop.support.port.TransactionRunner;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** The clip of a product: its seller sends it, everybody can play it. */
public class ProductVideoUseCase {

    public static final String VIDEO_PATH = "/api/v1/products/videos/";

    private final ProductVideos videos;
    private final VideoStorage storage;
    private final ManageSellerCatalogUseCase sellerCatalog;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ProductVideoUseCase(
            ProductVideos videos,
            VideoStorage storage,
            ManageSellerCatalogUseCase sellerCatalog,
            TransactionRunner transactions,
            Clock clock) {
        this.videos = videos;
        this.storage = storage;
        this.sellerCatalog = sellerCatalog;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** Returns the address of the new video. */
    public String replace(String sellerSub, UUID productId, byte[] content) {
        VideoFile file = VideoFile.check(content);
        sellerCatalog.requireOwnProduct(sellerSub, productId);
        StoredVideo video = storage.save(file);
        use(sellerSub, productId, video);
        return VIDEO_PATH + video.id();
    }

    public void remove(String sellerSub, UUID productId) {
        use(sellerSub, productId, null);
    }

    public StoredVideo find(UUID videoId) {
        return videos.findVisible(videoId).orElseThrow(ProductVideoUseCase::notFound);
    }

    /** Both ends are included. */
    public InputStream read(StoredVideo video, long first, long last) {
        return storage.read(video.id(), first, last).orElseThrow(ProductVideoUseCase::notFound);
    }

    private void use(String sellerSub, UUID productId, StoredVideo video) {
        transactions.inTransaction(() -> {
            sellerCatalog.requireOwnProduct(sellerSub, productId);
            videos.replace(productId, video, Instant.now(clock));
            return null;
        });
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Video not found");
    }
}
