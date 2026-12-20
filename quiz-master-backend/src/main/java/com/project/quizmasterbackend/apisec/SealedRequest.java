package com.project.quizmasterbackend.apisec;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.Part;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the controllers see of a verified (and, when it was locked, decrypted) request: the plaintext as the body, the plaintext content type as
 * {@code Content-Type}, and a matching {@code Content-Length}. {@code getInputStream}, {@code getReader}, {@code getParts} and {@code getPart} all
 * read the buffered plaintext (spec 4.2, 6.2 step 14). For multipart the form fields are also served as request parameters, as Tomcat would.
 */
final class SealedRequest extends HttpServletRequestWrapper {

    private final byte[] body;
    private final String contentType;
    private final long maxFileSize;
    private List<MultipartBody.PartImpl> parts;
    private Map<String, String[]> parameters;

    SealedRequest(HttpServletRequest request, byte[] plaintext, String plaintextContentType, long maxFileSize) {
        super(request);
        this.body = plaintext;
        this.contentType = plaintextContentType;
        this.maxFileSize = maxFileSize;
    }

    private boolean multipart() {
        return contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("multipart/");
    }

    @Override public String getContentType() { return contentType; }
    @Override public int getContentLength() { return body.length; }
    @Override public long getContentLengthLong() { return body.length; }

    @Override
    public String getHeader(String name) {
        if ("Content-Type".equalsIgnoreCase(name)) return contentType;
        if ("Content-Length".equalsIgnoreCase(name)) return Integer.toString(body.length);
        return super.getHeader(name);
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
        if ("Content-Type".equalsIgnoreCase(name)) return contentType == null ? Collections.emptyEnumeration() : Collections.enumeration(List.of(contentType));
        if ("Content-Length".equalsIgnoreCase(name)) return Collections.enumeration(List.of(Integer.toString(body.length)));
        return super.getHeaders(name);
    }

    @Override
    public ServletInputStream getInputStream() {
        ByteArrayInputStream in = new ByteArrayInputStream(body);
        return new ServletInputStream() {
            @Override public int read() { return in.read(); }
            @Override public int read(byte[] b, int off, int len) { return in.read(b, off, len); }
            @Override public boolean isFinished() { return in.available() == 0; }
            @Override public boolean isReady() { return true; }
            @Override public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
        };
    }

    @Override
    public BufferedReader getReader() {
        Charset cs = StandardCharsets.UTF_8;
        if (contentType != null) {
            int i = contentType.toLowerCase(Locale.ROOT).indexOf("charset=");
            if (i >= 0) {
                try {
                    cs = Charset.forName(contentType.substring(i + 8).replace("\"", "").split(";")[0].trim());
                } catch (RuntimeException e) {
                    cs = StandardCharsets.UTF_8;
                }
            }
        }
        return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(body), cs));
    }

    // ---------------------------------------------------------------- multipart

    @Override
    public Collection<Part> getParts() throws IOException, ServletException {
        if (!multipart()) throw new ServletException("Content-Type is not multipart/form-data");
        if (parts == null) parts = MultipartBody.parse(body, contentType, maxFileSize);
        return new ArrayList<>(parts);
    }

    @Override
    public Part getPart(String name) throws IOException, ServletException {
        for (Part p : getParts()) if (p.getName().equals(name)) return p;
        return null;
    }

    private Map<String, String[]> parameters() {
        if (parameters != null) return parameters;
        Map<String, List<String>> m = new LinkedHashMap<>();
        // the query string, decoded here: asking the real request would make Tomcat look for form fields in a body it no longer holds
        String q = getQueryString();
        if (q != null && !q.isEmpty()) {
            for (String piece : q.split("&")) {
                if (piece.isEmpty()) continue;
                int eq = piece.indexOf('=');
                String n = URLDecoder.decode(eq < 0 ? piece : piece.substring(0, eq), StandardCharsets.UTF_8);
                String v = eq < 0 ? "" : URLDecoder.decode(piece.substring(eq + 1), StandardCharsets.UTF_8);
                m.computeIfAbsent(n, k -> new ArrayList<>()).add(v);
            }
        }
        try {
            for (MultipartBody.PartImpl p : MultipartBody.parse(body, contentType, Long.MAX_VALUE)) {
                if (!p.isFile()) m.computeIfAbsent(p.getName(), k -> new ArrayList<>()).add(p.text());
            }
        } catch (IOException e) {
            // an unreadable body has no fields; getParts reports the problem when a controller asks for the parts
        }
        Map<String, String[]> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(k, v.toArray(new String[0])));
        parameters = out;
        return out;
    }

    @Override
    public String getParameter(String name) {
        if (!multipart()) return super.getParameter(name);
        String[] v = parameters().get(name);
        return v == null || v.length == 0 ? null : v[0];
    }

    @Override
    public String[] getParameterValues(String name) {
        return multipart() ? parameters().get(name) : super.getParameterValues(name);
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        return multipart() ? Collections.unmodifiableMap(parameters()) : super.getParameterMap();
    }

    @Override
    public Enumeration<String> getParameterNames() {
        return multipart() ? Collections.enumeration(parameters().keySet()) : super.getParameterNames();
    }
}
