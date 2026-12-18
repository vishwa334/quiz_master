package com.project.quizmasterbackend.support;

import java.util.Optional;

/**
 * The only image types the media library accepts, recognised from the file's first bytes (magic numbers).
 * The client's content type and file name are never trusted. SVG, GIF and everything else are rejected.
 */
public enum ImageType {
    PNG("image/png", "png"),
    JPEG("image/jpeg", "jpg"),
    WEBP("image/webp", "webp");

    private final String contentType;
    private final String extension;

    ImageType(String contentType, String extension) {
        this.contentType = contentType;
        this.extension = extension;
    }

    public String contentType() {
        return contentType;
    }

    public String extension() {
        return extension;
    }

    public static Optional<ImageType> detect(byte[] b) {
        if (b == null) return Optional.empty();
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return Optional.of(PNG);
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return Optional.of(JPEG);
        }
        if (b.length >= 16 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return Optional.of(WEBP);
        }
        return Optional.empty();
    }

    /** Width and height from the WebP header (VP8, VP8L, VP8X); null when the header is not understood. */
    public static int[] webpSize(byte[] b) {
        if (b == null || b.length < 30) return null;
        String chunk = new String(b, 12, 4, java.nio.charset.StandardCharsets.US_ASCII);
        switch (chunk) {
            case "VP8X": {
                int w = 1 + (u8(b, 24) | u8(b, 25) << 8 | u8(b, 26) << 16);
                int h = 1 + (u8(b, 27) | u8(b, 28) << 8 | u8(b, 29) << 16);
                return new int[]{w, h};
            }
            case "VP8 ": {
                if (u8(b, 23) != 0x9D || u8(b, 24) != 0x01 || u8(b, 25) != 0x2A) return null;
                int w = (u8(b, 26) | u8(b, 27) << 8) & 0x3FFF;
                int h = (u8(b, 28) | u8(b, 29) << 8) & 0x3FFF;
                return new int[]{w, h};
            }
            case "VP8L": {
                if (u8(b, 20) != 0x2F) return null;
                long bits = u8(b, 21) | (long) u8(b, 22) << 8 | (long) u8(b, 23) << 16 | (long) u8(b, 24) << 24;
                return new int[]{(int) (bits & 0x3FFF) + 1, (int) ((bits >> 14) & 0x3FFF) + 1};
            }
            default:
                return null;
        }
    }

    private static int u8(byte[] b, int i) {
        return b[i] & 0xFF;
    }
}
