# Where do uploaded pictures live?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A seller uploads a large picture and the catalog may create a small copy for cards. Object bytes live in S3-compatible storage while the catalog references IDs.

```mermaid
flowchart TD
    A["New picture ID"] --> B["Optional smaller copy"]
    B --> C["Object storage"]
```

## How it works

[S3PictureStorage.java · L59–65](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/storage/S3PictureStorage.java#L59-L65)

```java
public StoredPicture save(PictureFile file, boolean withSmall) {
    UUID id = UUID.randomUUID();
    Optional<byte[]> small = withSmall ? SmallPicture.of(file) : Optional.empty();
    unused.announce(id, Instant.now(clock).plus(TIME_TO_USE));
    write(id, file, small.orElse(null));
    return new StoredPicture(id, file.contentType(), small.isPresent());
}
```

The adapter creates a unique ID, registers it for cleanup and writes the object. Missing keys or buckets can fall back to legacy database storage.

[S3PictureStorage.java · L68–77](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/storage/S3PictureStorage.java#L68-L77)

```java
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
```

## Failure and limits

A general SDK failure surfaces as a storage error. A database-only backup cannot recover all images. Check the object archive too.

## How to check

Inspect PictureStorageJob for migration and cleanup. Compare the two catch branches before diagnosing a missing picture.

Related · [Who sees a question before the shop answers?](questions.md)

---

Previous · [Can one bad CSV product stop a whole upload?](catalog-import.md) · Next · [Why can a paid buyer still be unable to review?](reviews.md)
