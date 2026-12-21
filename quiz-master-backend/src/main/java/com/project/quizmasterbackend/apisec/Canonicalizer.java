package com.project.quizmasterbackend.apisec;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.StringJoiner;

/**
 * Canonical method, path and query of qm-sec/1 (spec 5.1 to 5.3). Both sides produce the same text from the same request; anything that cannot
 * be canonicalised is {@link SecCode#SEC_ENVELOPE_INVALID}. The server calls these with the raw request URI and raw query string.
 */
public final class Canonicalizer {

    private static final int MAX_PATH = 2048;

    private Canonicalizer() {
    }

    /** 5.1: GET POST PUT PATCH DELETE, upper case. */
    public static String method(String method) {
        if (method == null) throw invalid();
        return switch (method) {
            case "GET", "POST", "PUT", "PATCH", "DELETE" -> method;
            default -> throw invalid();
        };
    }

    /** 5.2: input is the raw, not decoded, path (request.getRequestURI()). */
    public static String path(String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > MAX_PATH || raw.charAt(0) != '/' || raw.indexOf('?') >= 0 || raw.indexOf('#') >= 0) {
            throw invalid();
        }
        byte[] in = raw.getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(in.length + 16);
        for (int i = 0; i < in.length; i++) {
            int c = in[i] & 0xff;
            if (c == '%') {
                if (i + 2 >= in.length) throw invalid();
                int hi = hex(in[i + 1]), lo = hex(in[i + 2]);
                if (hi < 0 || lo < 0) throw invalid();
                int b = hi * 16 + lo;
                if (b == 0x2F || b == 0x5C || b == 0x00) throw invalid();
                if (unreserved(b)) out.append((char) b);
                else pct(out, b);
                i += 2;
            } else if (c < 0x80 && (unreserved(c) || "!$&'()*+,;=:@/".indexOf(c) >= 0)) {
                out.append((char) c);
            } else {
                pct(out, c);
            }
        }
        String canonical = out.toString();
        String[] segments = canonical.substring(1).split("/", -1);
        for (int i = 0; i < segments.length; i++) {
            String s = segments[i];
            if (s.equals(".") || s.equals("..")) throw invalid();
            if (s.isEmpty() && i != segments.length - 1) throw invalid();
        }
        return canonical;
    }

    /** 5.3: input is the raw query without the leading '?' (request.getQueryString()); null or empty gives "-". */
    public static String query(String raw) {
        if (raw == null || raw.isEmpty()) return "-";
        List<String[]> pairs = new ArrayList<>();
        for (String piece : raw.split("&", -1)) {
            if (piece.isEmpty()) continue;
            int eq = piece.indexOf('=');
            String name = eq < 0 ? piece : piece.substring(0, eq);
            String value = eq < 0 ? "" : piece.substring(eq + 1);
            pairs.add(new String[]{encode(formDecode(name)), encode(formDecode(value))});
        }
        if (pairs.isEmpty()) return "-";
        pairs.sort(Comparator.<String[], String>comparing(p -> p[0]).thenComparing(p -> p[1]));
        StringJoiner joined = new StringJoiner("&");
        for (String[] p : pairs) joined.add(p[0] + "=" + p[1]);
        return joined.toString();
    }

    // ---------------------------------------------------------------- helpers

    private static boolean unreserved(int c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '.' || c == '_' || c == '~';
    }

    private static void pct(StringBuilder out, int b) {
        out.append('%').append(Character.toUpperCase(Character.forDigit((b >> 4) & 0xf, 16))).append(Character.toUpperCase(Character.forDigit(b & 0xf, 16)));
    }

    /** Form decoding: '+' is a space, %XY a byte (bad hex rejects), then strict UTF-8 (invalid bytes reject). */
    private static String formDecode(String s) {
        byte[] in = s.getBytes(StandardCharsets.UTF_8);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(in.length);
        for (int i = 0; i < in.length; i++) {
            int c = in[i] & 0xff;
            if (c == '+') {
                out.write(' ');
            } else if (c == '%') {
                if (i + 2 >= in.length) throw invalid();
                int hi = hex(in[i + 1]), lo = hex(in[i + 2]);
                if (hi < 0 || lo < 0) throw invalid();
                out.write(hi * 16 + lo);
                i += 2;
            } else {
                out.write(c);
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(out.toByteArray())).toString();
        } catch (CharacterCodingException e) {
            throw invalid();
        }
    }

    /** Unreserved bytes as they are, every other UTF-8 byte as %XX with upper-case hex. */
    private static String encode(String s) {
        StringBuilder out = new StringBuilder();
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
            int c = x & 0xff;
            if (c < 0x80 && unreserved(c)) out.append((char) c);
            else pct(out, c);
        }
        return out.toString();
    }

    private static int hex(byte b) {
        int c = b & 0xff;
        return c < 0x80 ? Character.digit(c, 16) : -1;
    }

    private static SecException invalid() {
        return new SecException(SecCode.SEC_ENVELOPE_INVALID);
    }
}
