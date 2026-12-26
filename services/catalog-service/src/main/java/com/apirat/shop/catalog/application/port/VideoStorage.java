package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.StoredVideo;
import com.apirat.shop.catalog.domain.model.VideoFile;
import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;

/** The files of videos. Like a picture, a video never changes. */
public interface VideoStorage {

    /** Not part of a transaction. The file is deleted after a while when nothing uses it by then. */
    StoredVideo save(VideoFile file);

    /** A part of the file, both ends included. Whoever reads it closes it. */
    Optional<InputStream> read(UUID videoId, long first, long last);
}
