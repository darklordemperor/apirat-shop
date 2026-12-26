package com.apirat.shop.catalog.infrastructure.scheduling;

import com.apirat.shop.catalog.application.port.PictureStorageException;
import com.apirat.shop.catalog.infrastructure.storage.S3PictureStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes files that nothing uses, and moves pictures out of the database that were uploaded before the storage. */
@Component
public class PictureStorageJob {

    private static final Logger log = LoggerFactory.getLogger(PictureStorageJob.class);

    private final S3PictureStorage storage;

    public PictureStorageJob(S3PictureStorage storage) {
        this.storage = storage;
    }

    @Scheduled(fixedDelayString = "${app.storage.cleanup-interval-ms:60000}")
    public void run() {
        try {
            int moved = 0;
            while (storage.moveOneFromDatabase()) {
                moved++;
            }
            int deleted = storage.deleteUnused();
            if (moved + deleted > 0) {
                log.info("Pictures moved to the storage: {}, unused ones deleted: {}", moved, deleted);
            }
        } catch (PictureStorageException ex) {
            log.warn("Will try again: {}", ex.toString());
        }
    }
}
