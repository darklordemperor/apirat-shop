package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.usecase.ProductVideoUseCase;
import com.apirat.shop.catalog.domain.model.StoredVideo;
import com.apirat.shop.catalog.domain.model.VideoFile;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The clip on the page of a product. */
@RestController
public class ProductVideoController {

    /** As for pictures: a video never changes, but one of a blocked product should not stay forever. */
    private static final CacheControl CACHE =
            CacheControl.maxAge(Duration.ofDays(7)).cachePublic().immutable();

    private static final String OF_SELLER = "/api/v1/seller/products/{id}/video";

    private final ProductVideoUseCase videos;

    public ProductVideoController(ProductVideoUseCase videos) {
        this.videos = videos;
    }

    /** Public. Browsers ask for parts, and Safari plays nothing without them. */
    @GetMapping(ProductVideoUseCase.VIDEO_PATH + "{id}")
    public ResponseEntity<InputStreamResource> play(
            @PathVariable UUID id, @RequestHeader(name = HttpHeaders.RANGE, required = false) String range) {
        StoredVideo video = videos.find(id);
        long size = video.bytes();
        long first = 0;
        long last = size - 1;
        if (range != null) {
            try {
                List<HttpRange> parts = HttpRange.parseRanges(range);
                first = parts.getFirst().getRangeStart(size);
                last = parts.getFirst().getRangeEnd(size);
            } catch (IllegalArgumentException | NoSuchElementException ex) {
                return notInFile(size);
            }
            if (first > last) {
                return notInFile(size);
            }
        }
        ResponseEntity.BodyBuilder response = ResponseEntity.status(
                        range == null ? HttpStatus.OK : HttpStatus.PARTIAL_CONTENT)
                .cacheControl(CACHE)
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .contentType(MediaType.parseMediaType(video.contentType()))
                .contentLength(last - first + 1);
        if (range != null) {
            response.header(HttpHeaders.CONTENT_RANGE, "bytes %d-%d/%d".formatted(first, last, size));
        }
        return response.body(new InputStreamResource(videos.read(video, first, last)));
    }

    /** The body is the file itself. */
    @PutMapping(
            path = OF_SELLER,
            consumes = {"video/mp4", "video/webm"})
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    public VideoResponse replace(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, InputStream body)
            throws IOException {
        return new VideoResponse(videos.replace(jwt.getSubject(), id, body.readNBytes(VideoFile.MAX_BYTES + 1)));
    }

    @DeleteMapping(OF_SELLER)
    @PreAuthorize("hasAuthority('SHOP_PRODUCTS')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        videos.remove(jwt.getSubject(), id);
    }

    private static ResponseEntity<InputStreamResource> notInFile(long size) {
        return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                .header(HttpHeaders.CONTENT_RANGE, "bytes */" + size)
                .build();
    }

    public record VideoResponse(String videoUrl) {}
}
