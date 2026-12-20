package com.project.quizmasterbackend.apisec;

import jakarta.servlet.http.Part;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A small multipart/form-data reader for the plaintext of a sealed upload (spec 4.2: the request wrapper must serve getParts and getPart from the
 * buffered body, because the real servlet request no longer holds the bytes). It works on bytes, so binary files pass through unchanged.
 */
final class MultipartBody {

    private MultipartBody() {
    }

    /** One part, as the servlet API sees it. */
    static final class PartImpl implements Part {
        private final String name;
        private final String filename;
        private final Map<String, String> headers;
        private final byte[] content;

        PartImpl(String name, String filename, Map<String, String> headers, byte[] content) {
            this.name = name;
            this.filename = filename;
            this.headers = headers;
            this.content = content;
        }

        @Override public InputStream getInputStream() { return new ByteArrayInputStream(content); }
        @Override public String getContentType() { return headers.get("content-type"); }
        @Override public String getName() { return name; }
        @Override public String getSubmittedFileName() { return filename; }
        @Override public long getSize() { return content.length; }
        @Override public void write(String fileName) throws IOException { Files.copy(new ByteArrayInputStream(content), Path.of(fileName), StandardCopyOption.REPLACE_EXISTING); }
        @Override public void delete() { /* nothing is stored on disk */ }
        @Override public String getHeader(String n) { return headers.get(n.toLowerCase(Locale.ROOT)); }
        @Override public Collection<String> getHeaders(String n) { String v = getHeader(n); return v == null ? List.of() : List.of(v); }
        @Override public Collection<String> getHeaderNames() { return headers.keySet(); }

        boolean isFile() { return filename != null; }
        String text() { return new String(content, StandardCharsets.UTF_8); }
    }

    /** The boundary of a QM-Sec-Content-Type / Content-Type value, or null. */
    static String boundary(String contentType) {
        if (contentType == null) return null;
        int i = contentType.toLowerCase(Locale.ROOT).indexOf("boundary=");
        if (i < 0) return null;
        String b = contentType.substring(i + 9).trim();
        if (b.startsWith("\"")) b = b.substring(1, b.indexOf('"', 1) < 0 ? b.length() : b.indexOf('"', 1));
        int semi = b.indexOf(';');
        return semi >= 0 ? b.substring(0, semi) : b;
    }

    /**
     * @param maxFileSize the largest file part in bytes (spring.servlet.multipart.max-file-size); a larger one is the same failure Tomcat reports
     * @throws IOException when the body is not valid multipart
     */
    static List<PartImpl> parse(byte[] body, String contentType, long maxFileSize) throws IOException {
        String boundary = boundary(contentType);
        if (boundary == null || boundary.isEmpty()) throw new IOException("Missing multipart boundary");
        byte[] delim = ("--" + boundary).getBytes(StandardCharsets.ISO_8859_1);
        byte[] nextDelim = ("\r\n--" + boundary).getBytes(StandardCharsets.ISO_8859_1);
        List<PartImpl> parts = new ArrayList<>();
        int pos = indexOf(body, delim, 0);
        if (pos < 0) throw new IOException("No multipart delimiter");
        pos += delim.length;
        while (true) {
            if (pos + 1 < body.length && body[pos] == '-' && body[pos + 1] == '-') break;                 // closing delimiter
            if (pos + 1 >= body.length || body[pos] != '\r' || body[pos + 1] != '\n') throw new IOException("Malformed multipart body");
            int hdrStart = pos + 2;
            int headerEnd = indexOf(body, new byte[]{'\r', '\n', '\r', '\n'}, pos);
            if (headerEnd < 0) throw new IOException("Malformed multipart headers");
            Map<String, String> headers = new LinkedHashMap<>();
            if (headerEnd >= hdrStart) {
                String headerText = new String(body, hdrStart, headerEnd - hdrStart, StandardCharsets.UTF_8);
                for (String line : headerText.split("\r\n")) {
                    int colon = line.indexOf(':');
                    if (colon > 0) headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
                }
            }
            int contentStart = headerEnd + 4;
            int end = indexOf(body, nextDelim, contentStart);
            if (end < 0) throw new IOException("Unterminated multipart part");
            byte[] content = java.util.Arrays.copyOfRange(body, contentStart, end);
            String disposition = headers.get("content-disposition");
            String name = param(disposition, "name");
            if (name == null) throw new IOException("Part without a name");
            String filename = param(disposition, "filename");
            if (filename != null && content.length > maxFileSize) {
                throw new IllegalStateException("The field " + name + " exceeds its maximum permitted size of " + maxFileSize + " bytes.");
            }
            parts.add(new PartImpl(name, filename, headers, content));
            pos = end + nextDelim.length;
        }
        return parts;
    }

    /** The value of {@code key="..."} (or an unquoted token) of a Content-Disposition value, or null. Keys match on a word boundary ("name" not "filename"). */
    static String param(String disposition, String key) {
        if (disposition == null) return null;
        String lower = disposition.toLowerCase(Locale.ROOT);
        int from = 0;
        while (true) {
            int i = lower.indexOf(key + "=", from);
            if (i < 0) return null;
            if (i > 0 && lower.charAt(i - 1) != ' ' && lower.charAt(i - 1) != ';') {
                from = i + 1;
                continue;
            }
            int v = i + key.length() + 1;
            if (v < disposition.length() && disposition.charAt(v) == '"') {
                StringBuilder sb = new StringBuilder();
                for (int j = v + 1; j < disposition.length(); j++) {
                    char c = disposition.charAt(j);
                    if (c == '\\' && j + 1 < disposition.length()) sb.append(disposition.charAt(++j));
                    else if (c == '"') return sb.toString();
                    else sb.append(c);
                }
                return sb.toString();
            }
            int e = v;
            while (e < disposition.length() && disposition.charAt(e) != ';') e++;
            return disposition.substring(v, e).trim();
        }
    }

    private static int indexOf(byte[] hay, byte[] needle, int from) {
        outer:
        for (int i = Math.max(from, 0); i <= hay.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) if (hay[i + j] != needle[j]) continue outer;
            return i;
        }
        return -1;
    }
}
