package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.domain.model.PictureFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Optional;

/** Makes the copy of a picture that lists show, where it is only a few centimeters wide. */
final class SmallPicture {

    static final String CONTENT_TYPE = "image/jpeg";
    /** Of the shorter side: enough for a card on a sharp phone screen. */
    static final int SIZE = 400;
    /** A file of 1 MB can claim to be gigantic, and all of its pixels would have to fit into memory. */
    private static final long MAX_PIXELS = 16_000_000;

    private static final Logger log = LoggerFactory.getLogger(SmallPicture.class);

    private SmallPicture() {
    }

    /** Empty when it is small already, too large, broken, or of a type that Java cannot read (WebP). */
    static Optional<byte[]> of(PictureFile file) {
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(file.content()))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return Optional.empty();
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                return shrink(reader);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException ex) {
            // The readers of Java throw all kinds of exceptions for broken files. The original still works for lists.
            log.info("No small copy of a picture: {}", ex.toString());
            return Optional.empty();
        }
    }

    private static Optional<byte[]> shrink(ImageReader reader) throws IOException {
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        int shorter = Math.min(width, height);
        if (shorter <= SIZE || (long) width * height > MAX_PIXELS) {
            return Optional.empty();
        }
        // Reading only every n-th pixel saves memory; twice the size is left for a smooth result
        int step = Math.max(1, shorter / (2 * SIZE));
        ImageReadParam everyNth = reader.getDefaultReadParam();
        everyNth.setSourceSubsampling(step, step, 0, 0);
        BufferedImage original = reader.read(0, everyNth);

        double scale = (double) SIZE / shorter;
        BufferedImage small = new BufferedImage(
                (int) Math.round(width * scale), (int) Math.round(height * scale), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = small.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            // JPEG has no transparency
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, small.getWidth(), small.getHeight());
            graphics.drawImage(original, 0, 0, small.getWidth(), small.getHeight(), null);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        return ImageIO.write(small, "jpeg", encoded) ? Optional.of(encoded.toByteArray()) : Optional.empty();
    }
}
