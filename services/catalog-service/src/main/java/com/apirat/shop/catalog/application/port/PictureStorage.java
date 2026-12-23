package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import java.util.Optional;
import java.util.UUID;

/** The files of pictures. A picture never changes; a new one gets a new id. */
public interface PictureStorage {

    /**
     * Not part of a transaction. The file is deleted after a while when no product and no message uses it by then.
     * {@code withSmall} also makes a copy for lists, if the picture is large enough.
     */
    StoredPicture save(PictureFile file, boolean withSmall);

    Optional<PictureFile> read(UUID pictureId, boolean small);
}
