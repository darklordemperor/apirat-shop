package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.StoredPicture;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Which products use which pictures of the {@link PictureStorage}. */
public interface ProductPictures {

    /** Makes it the picture of the product. The oldest pictures of the product are deleted beyond a small number. */
    void replace(UUID productId, StoredPicture picture, String url, Instant now);

    /** Makes it the picture of a value of the first option group. Old ones are deleted in the same way. */
    void replaceForOption(UUID productId, String optionValue, StoredPicture picture, String url, Instant now);

    /** The option value shows the picture of the product afterwards. */
    void removeForOption(UUID productId, String optionValue, Instant now);

    /** Adds it to the further pictures of the product. Returns false when there are {@code max} already. */
    boolean addToGallery(UUID productId, StoredPicture picture, int max, Instant now);

    /** Returns false when it is not one of the further pictures of the product. */
    boolean removeFromGallery(UUID productId, UUID pictureId, Instant now);

    /** The product has no picture afterwards. */
    void remove(UUID productId, Instant now);

    /** Also for pictures of reviews and shops. Empty for unknown pictures and when an admin blocked the product or the seller. */
    Optional<StoredPicture> findVisible(UUID pictureId);
}
