package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.PictureFile;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Uploaded product pictures. A picture never changes; a new one gets a new id. */
public interface ProductPictures {

    /** Makes it the picture of the product. The oldest pictures of the product are deleted beyond a small number. */
    void replace(UUID productId, UUID pictureId, String url, PictureFile file, Instant now);

    /** Makes it the picture of a value of the first option group. Old ones are deleted in the same way. */
    void replaceForOption(
            UUID productId, String optionValue, UUID pictureId, String url, PictureFile file, Instant now);

    /** The option value shows the picture of the product afterwards. */
    void removeForOption(UUID productId, String optionValue, Instant now);

    /** Adds it to the further pictures of the product. Returns false when there are {@code max} already. */
    boolean addToGallery(UUID productId, UUID pictureId, PictureFile file, int max, Instant now);

    /** Returns false when it is not one of the further pictures of the product. */
    boolean removeFromGallery(UUID productId, UUID pictureId, Instant now);

    /** The product has no picture afterwards. */
    void remove(UUID productId, Instant now);

    /**
     * Empty for unknown pictures and when an admin blocked the product or the seller. {@code small} asks for the copy
     * for lists, and gets the original when there is none.
     */
    Optional<PictureFile> findVisible(UUID pictureId, boolean small);
}
