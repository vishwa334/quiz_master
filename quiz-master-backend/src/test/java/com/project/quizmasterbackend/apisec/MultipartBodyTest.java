package com.project.quizmasterbackend.apisec;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.Part;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The multipart reader and the request wrapper that serve a verified, decrypted body to the controllers (spec 4.2). */
class MultipartBodyTest {

    static byte[] body(String boundary, byte[] file) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("preamble\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"note\"\r\n\r\nhello \"quoted\" note\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a b.bin\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(file);
        out.write(("\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"empty\"\r\n\r\n\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    @Test
    void binaryFilesFieldsAndEmptyPartsSurvive() throws IOException {
        byte[] file = new byte[5000];
        for (int i = 0; i < file.length; i++) file[i] = (byte) i;                  // includes CR, LF and dashes
        file[10] = '\r';
        file[11] = '\n';
        file[12] = '-';
        file[13] = '-';
        List<MultipartBody.PartImpl> parts = MultipartBody.parse(body("XyZ-1", file), "multipart/form-data; boundary=XyZ-1", 1 << 20);
        assertThat(parts).hasSize(3);
        assertThat(parts.get(0).getName()).isEqualTo("note");
        assertThat(parts.get(0).isFile()).isFalse();
        assertThat(parts.get(0).text()).isEqualTo("hello \"quoted\" note");
        assertThat(parts.get(1).getSubmittedFileName()).isEqualTo("a b.bin");
        assertThat(parts.get(1).getContentType()).isEqualTo("application/octet-stream");
        assertThat(parts.get(1).getSize()).isEqualTo(5000);
        assertThat(parts.get(1).getInputStream().readAllBytes()).isEqualTo(file);
        assertThat(parts.get(2).getSize()).isZero();
        assertThat(parts.get(1).getHeader("Content-Disposition")).contains("filename=\"a b.bin\"");
    }

    @Test
    void anOversizedFileIsTheSameFailureTomcatReports() {
        assertThatThrownBy(() -> MultipartBody.parse(body("B", new byte[100]), "multipart/form-data; boundary=B", 50))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("exceeds").hasMessageContaining("size");
    }

    @Test
    void brokenBodiesAreIoErrors() {
        assertThatThrownBy(() -> MultipartBody.parse("nothing".getBytes(), "multipart/form-data; boundary=B", 10)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> MultipartBody.parse("--B\r\nContent-Disposition: form-data; name=\"a\"\r\n\r\nno end".getBytes(), "multipart/form-data; boundary=B", 10))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> MultipartBody.parse("x".getBytes(), "multipart/form-data", 10)).isInstanceOf(IOException.class);
    }

    @Test
    void theWrapperServesBodyTypeLengthPartsAndFormFields() throws Exception {
        MockHttpServletRequest real = new MockHttpServletRequest("POST", "/api/x");
        real.setQueryString("q=a%20b&q=c");
        real.setContentType("application/qm-sec");
        real.setContent(new byte[]{1, 2, 3});
        byte[] plain = body("B7", "file-bytes".getBytes());
        SealedRequest w = new SealedRequest(real, plain, "multipart/form-data; boundary=B7", 1 << 20);
        assertThat(w.getContentType()).isEqualTo("multipart/form-data; boundary=B7");
        assertThat(w.getHeader("content-type")).isEqualTo("multipart/form-data; boundary=B7");
        assertThat(w.getContentLength()).isEqualTo(plain.length);
        assertThat(w.getContentLengthLong()).isEqualTo(plain.length);
        assertThat(w.getInputStream().readAllBytes()).isEqualTo(plain);
        assertThat(w.getParts()).hasSize(3);
        Part file = w.getPart("file");
        assertThat(new String(file.getInputStream().readAllBytes())).isEqualTo("file-bytes");
        assertThat(w.getPart("missing")).isNull();
        assertThat(w.getParameter("note")).isEqualTo("hello \"quoted\" note");
        assertThat(w.getParameterValues("q")).containsExactly("a b", "c");
        assertThat(w.getParameter("file")).isNull();                               // a file is not a form field
        assertThat(Arrays.asList(w.getParameterMap().keySet().toArray())).contains("note", "q", "empty");
    }

    @Test
    void theWrapperServesJsonAsReaderAndStreamAndRefusesPartsForJson() throws Exception {
        MockHttpServletRequest real = new MockHttpServletRequest("PUT", "/api/x");
        byte[] json = "{\"name\":\"Jos\u00e9\"}".getBytes(StandardCharsets.UTF_8);
        SealedRequest w = new SealedRequest(real, json, "application/json", 1024);
        assertThat(w.getReader().readLine()).isEqualTo("{\"name\":\"Jos\u00e9\"}");
        assertThat(w.getInputStream().readAllBytes()).isEqualTo(json);
        assertThat(w.getInputStream().isFinished()).isFalse();
        assertThatThrownBy(w::getParts).isInstanceOf(ServletException.class);
        SealedRequest empty = new SealedRequest(real, new byte[0], null, 1024);
        assertThat(empty.getContentType()).isNull();
        assertThat(empty.getContentLength()).isZero();
        assertThat(empty.getHeaders("Content-Type").hasMoreElements()).isFalse();
    }
}
