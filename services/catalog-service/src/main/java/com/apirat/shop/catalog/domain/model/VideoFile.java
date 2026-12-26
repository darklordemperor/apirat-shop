package com.apirat.shop.catalog.domain.model;

import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import java.nio.charset.StandardCharsets;

/** A clip that browsers can play. As with pictures, the type comes from the content. */
public final class VideoFile {

    public static final int MAX_BYTES = 15 * 1024 * 1024;

    private final String contentType;
    private final byte[] content;

    private VideoFile(String contentType, byte[] content) {
        this.contentType = contentType;
        this.content = content;
    }

    /** For a file that a seller sends. */
    public static VideoFile check(byte[] content) {
        if (content.length > MAX_BYTES) {
            throw new InvalidProductException("video-too-large", "The video is larger than 15 MB");
        }
        return new VideoFile(detectType(content), content);
    }

    public String contentType() {
        return contentType;
    }

    public byte[] content() {
        return content;
    }

    private static String detectType(byte[] content) {
        if (content.length >= 12 && "ftyp".equals(new String(content, 4, 4, StandardCharsets.US_ASCII))) {
            // QuickTime has the same start, but few browsers play it
            if (!"qt  ".equals(new String(content, 8, 4, StandardCharsets.US_ASCII))) {
                return "video/mp4";
            }
        } else if (content.length >= 4
                && (content[0] & 0xFF) == 0x1A
                && (content[1] & 0xFF) == 0x45
                && (content[2] & 0xFF) == 0xDF
                && (content[3] & 0xFF) == 0xA3) {
            return "video/webm";
        }
        throw new InvalidProductException("video-type", "The video must be an MP4 or WebM file");
    }
}
