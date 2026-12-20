package com.project.quizmasterbackend.apisec;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Holds the inner answer (status, content type and body) until the filter has sealed it (spec 7.1). Other headers (Cache-Control, Content-Disposition,
 * cookies and so on) pass straight to the real response; Content-Type and Content-Length are the filter's to set, so they are captured here.
 */
final class BufferedResponse extends HttpServletResponseWrapper {

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private int status = HttpServletResponse.SC_OK;
    private String contentType;
    private String characterEncoding;
    private PrintWriter writer;
    private ServletOutputStream stream;
    private boolean errorSent;

    BufferedResponse(HttpServletResponse response) {
        super(response);
    }

    @Override public void setStatus(int sc) { status = sc; }
    @Override public int getStatus() { return status; }

    @Override
    public void sendError(int sc, String msg) {
        status = sc;
        errorSent = true;
        buffer.reset();
    }

    @Override public void sendError(int sc) { sendError(sc, null); }

    @Override
    public void sendRedirect(String location) throws IOException {
        status = HttpServletResponse.SC_FOUND;
        super.setHeader("Location", location);
    }

    boolean errorSent() { return errorSent; }

    @Override public void setContentType(String type) { contentType = type; }
    @Override public String getContentType() { return contentType; }
    @Override public void setCharacterEncoding(String charset) { characterEncoding = charset; }
    @Override public String getCharacterEncoding() { return characterEncoding != null ? characterEncoding : "ISO-8859-1"; }
    @Override public void setContentLength(int len) { /* the filter sets the final length */ }
    @Override public void setContentLengthLong(long len) { /* the filter sets the final length */ }

    @Override
    public void setHeader(String name, String value) {
        if ("Content-Type".equalsIgnoreCase(name)) contentType = value;
        else if (!"Content-Length".equalsIgnoreCase(name)) super.setHeader(name, value);
    }

    @Override
    public void addHeader(String name, String value) {
        if ("Content-Type".equalsIgnoreCase(name)) contentType = value;
        else if (!"Content-Length".equalsIgnoreCase(name)) super.addHeader(name, value);
    }

    @Override public String getHeader(String name) { return "Content-Type".equalsIgnoreCase(name) ? contentType : super.getHeader(name); }
    @Override public boolean containsHeader(String name) { return "Content-Type".equalsIgnoreCase(name) ? contentType != null : super.containsHeader(name); }

    @Override
    public ServletOutputStream getOutputStream() {
        if (stream == null) {
            stream = new ServletOutputStream() {
                @Override public void write(int b) { buffer.write(b); }
                @Override public void write(byte[] b, int off, int len) { buffer.write(b, off, len); }
                @Override public boolean isReady() { return true; }
                @Override public void setWriteListener(WriteListener listener) { /* synchronous only */ }
            };
        }
        return stream;
    }

    @Override
    public PrintWriter getWriter() {
        if (writer == null) {
            Charset cs;
            try {
                cs = Charset.forName(getCharacterEncoding());
            } catch (RuntimeException e) {
                cs = StandardCharsets.ISO_8859_1;
            }
            writer = new PrintWriter(new OutputStreamWriter(buffer, cs), false);
        }
        return writer;
    }

    @Override
    public void flushBuffer() {
        if (writer != null) writer.flush();
    }

    @Override public boolean isCommitted() { return false; }

    @Override
    public void reset() {
        resetBuffer();
        status = HttpServletResponse.SC_OK;
        contentType = null;
    }

    @Override
    public void resetBuffer() {
        if (writer != null) writer.flush();
        buffer.reset();
    }

    /** The body written so far. */
    byte[] body() {
        if (writer != null) writer.flush();
        return buffer.toByteArray();
    }

    /** The inner content type exactly as set, or null; lower-cased only for comparisons by callers. */
    String innerContentType() {
        if (contentType == null) return null;
        if (characterEncoding != null && !contentType.toLowerCase(Locale.ROOT).contains("charset=") && contentType.startsWith("text/")) {
            return contentType + ";charset=" + characterEncoding;
        }
        return contentType;
    }
}
