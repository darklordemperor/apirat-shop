package com.apirat.shop.catalog.infrastructure.storage;

import com.apirat.shop.catalog.application.port.PictureStorage;
import com.apirat.shop.catalog.application.port.PictureStorageException;
import com.apirat.shop.catalog.application.port.VideoStorage;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import com.apirat.shop.catalog.domain.model.StoredVideo;
import com.apirat.shop.catalog.domain.model.VideoFile;
import com.apirat.shop.catalog.infrastructure.persistence.UnusedPictures;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** Also of videos: everything about files that nothing uses is the same. */
@Component
public class S3PictureStorage implements PictureStorage, VideoStorage {

    private static final Duration TIME_TO_USE = Duration.ofHours(1);
    private static final int DELETED_AT_ONCE = 100;

    private final S3Client s3;
    private final String bucket;
    private final UnusedPictures unused;
    private final JdbcClient jdbcClient;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public S3PictureStorage(
            S3Client s3,
            StorageProperties properties,
            UnusedPictures unused,
            JdbcClient jdbcClient,
            TransactionTemplate transactions,
            Clock clock) {
        this.s3 = s3;
        this.bucket = properties.bucket();
        this.unused = unused;
        this.jdbcClient = jdbcClient;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Override
    public StoredPicture save(PictureFile file, boolean withSmall) {
        UUID id = UUID.randomUUID();
        Optional<byte[]> small = withSmall ? SmallPicture.of(file) : Optional.empty();
        unused.announce(id, Instant.now(clock).plus(TIME_TO_USE));
        write(id, file, small.orElse(null));
        return new StoredPicture(id, file.contentType(), small.isPresent());
    }

    @Override
    public Optional<PictureFile> read(UUID pictureId, boolean small) {
        try {
            ResponseBytes<GetObjectResponse> file =
                    s3.getObjectAsBytes(request -> request.bucket(bucket).key(key(pictureId, small)));
            return Optional.of(PictureFile.stored(file.response().contentType(), file.asByteArrayUnsafe()));
        } catch (NoSuchKeyException | NoSuchBucketException ex) {
            return readFromDatabase(pictureId, small);
        } catch (SdkException ex) {
            throw new PictureStorageException("The picture storage does not answer", ex);
        }
    }

    @Override
    public StoredVideo save(VideoFile file) {
        UUID id = UUID.randomUUID();
        unused.announce(id, Instant.now(clock).plus(TIME_TO_USE));
        put(key(id, false), file.contentType(), file.content());
        return new StoredVideo(id, file.contentType(), file.content().length);
    }

    @Override
    public Optional<InputStream> read(UUID videoId, long first, long last) {
        try {
            return Optional.of(s3.getObject(
                    request -> request.bucket(bucket).key(key(videoId, false)).range("bytes=" + first + "-" + last)));
        } catch (NoSuchKeyException | NoSuchBucketException ex) {
            return Optional.empty();
        } catch (SdkException ex) {
            throw new PictureStorageException("The picture storage does not answer", ex);
        }
    }

    /** Returns how many files were deleted. */
    public int deleteUnused() {
        int deleted = 0;
        for (UUID id : unused.findDue(Instant.now(clock), DELETED_AT_ONCE)) {
            call(() -> {
                s3.deleteObject(request -> request.bucket(bucket).key(key(id, false)));
                return s3.deleteObject(request -> request.bucket(bucket).key(key(id, true)));
            });
            unused.forget(id);
            deleted++;
        }
        return deleted;
    }

    /** Moves one of the pictures from the time before the storage. Returns false when there are none. */
    public boolean moveOneFromDatabase() {
        // The lock keeps the picture from being deleted meanwhile, which would leave the file behind
        return Boolean.TRUE.equals(transactions.execute(status -> {
            Optional<OldPicture> old = jdbcClient
                    .sql("""
                            SELECT id, content_type, content, small_content FROM product_pictures
                            WHERE content IS NOT NULL LIMIT 1 FOR UPDATE SKIP LOCKED
                            """)
                    .query((rs, rowNum) -> new OldPicture(
                            rs.getObject("id", UUID.class),
                            PictureFile.stored(rs.getString("content_type"), rs.getBytes("content")),
                            rs.getBytes("small_content")))
                    .optional();
            old.ifPresent(picture -> {
                write(picture.id(), picture.file(), picture.small());
                jdbcClient
                        .sql("UPDATE product_pictures SET content = NULL, small_content = NULL WHERE id = :id")
                        .param("id", picture.id())
                        .update();
            });
            return old.isPresent();
        }));
    }

    private Optional<PictureFile> readFromDatabase(UUID pictureId, boolean small) {
        return jdbcClient
                .sql("""
                        SELECT CASE WHEN :small THEN :smallType ELSE content_type END AS content_type,
                               CASE WHEN :small THEN small_content ELSE content END AS content
                        FROM product_pictures WHERE id = :id AND content IS NOT NULL
                        """)
                .param("id", pictureId)
                .param("small", small)
                .param("smallType", SmallPicture.CONTENT_TYPE)
                .query((rs, rowNum) -> PictureFile.stored(rs.getString("content_type"), rs.getBytes("content")))
                .optional();
    }

    private void write(UUID id, PictureFile file, byte[] small) {
        put(key(id, false), file.contentType(), file.content());
        if (small != null) {
            put(key(id, true), SmallPicture.CONTENT_TYPE, small);
        }
    }

    private void put(String key, String contentType, byte[] content) {
        Supplier<Object> put = () -> s3.putObject(
                request -> request.bucket(bucket).key(key).contentType(contentType), RequestBody.fromBytes(content));
        call(() -> {
            try {
                return put.get();
            } catch (NoSuchBucketException ex) {
                // A new installation
                s3.createBucket(request -> request.bucket(bucket));
                return put.get();
            }
        });
    }

    private static void call(Supplier<Object> request) {
        try {
            request.get();
        } catch (SdkException ex) {
            throw new PictureStorageException("The picture storage does not answer", ex);
        }
    }

    private static String key(UUID id, boolean small) {
        return "pictures/" + id + (small ? "-small" : "");
    }

    private record OldPicture(UUID id, PictureFile file, byte[] small) {}
}
