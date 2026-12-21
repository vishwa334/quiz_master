package com.project.quizmasterbackend.apisec;

import java.util.Arrays;
import java.util.Base64;

/**
 * base64url of qm-sec/1 (spec section 2): RFC 4648 section 5 alphabet, no padding, no whitespace. The decoder rejects '=', any other character,
 * a length of 1 modulo 4 and non-canonical input (re-encoding must give the same text).
 */
public final class Base64Url {

    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private Base64Url() {
    }

    public static String encode(byte[] bytes) {
        return ENCODER.encodeToString(bytes);
    }

    /** Strict decode; any violation is SEC_ENVELOPE_INVALID. */
    public static byte[] decode(String text) {
        byte[] bytes = tryDecode(text);
        if (bytes == null) throw new SecException(SecCode.SEC_ENVELOPE_INVALID);
        return bytes;
    }

    /** Strict decode; null when the text is not canonical base64url. */
    public static byte[] tryDecode(String text) {
        if (text == null) return null;
        int n = text.length();
        if (n % 4 == 1) return null;
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
            if (!ok) return null;
        }
        byte[] bytes;
        try {
            bytes = DECODER.decode(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
        return Arrays.equals(ENCODER.encode(bytes), text.getBytes(java.nio.charset.StandardCharsets.US_ASCII)) ? bytes : null;
    }
}
