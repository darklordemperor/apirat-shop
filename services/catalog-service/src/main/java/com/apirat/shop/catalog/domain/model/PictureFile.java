package com.apirat.shop.catalog.domain.model;

import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * A picture that browsers can show. The type comes from the content, because the name and the type that a client
 * sends can be wrong on purpose. SVG is not accepted: it can contain scripts.
 */
public final class PictureFile {

    public static final int MAX_BYTES = 1024 * 1024;

    private final String contentType;
    private final byte[] content;

    private PictureFile(String contentType, byte[] content) {
        this.contentType = contentType;
        this.content = content;
    }

    /** For a file that a seller sends. */
    public static PictureFile check(byte[] content) {
        if (content.length > MAX_BYTES) {
            throw new InvalidProductException("picture-too-large", "The picture is larger than 1 MB");
        }
        return new PictureFile(detectType(content), content);
    }

    /** For a file that was checked before it was stored. */
    public static PictureFile stored(String contentType, byte[] content) {
        return new PictureFile(contentType, content);
    }

    public String contentType() {
        return contentType;
    }

    public byte[] content() {
        return content;
    }

    private static String detectType(byte[] content) {
        if (hasBytes(content, 0, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (hasBytes(content, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        if (hasText(content, 0, "RIFF") && hasText(content, 8, "WEBP")) {
            return "image/webp";
        }
        throw new InvalidProductException("picture-type", "The picture must be a JPEG, PNG or WebP file");
    }

    private static boolean hasText(byte[] content, int offset, String text) {
        byte[] expected = text.getBytes(StandardCharsets.US_ASCII);
        return content.length >= offset + expected.length
                && Arrays.equals(content, offset, offset + expected.length, expected, 0, expected.length);
    }

    private static boolean hasBytes(byte[] content, int offset, int... expected) {
        if (content.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((content[offset + i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
