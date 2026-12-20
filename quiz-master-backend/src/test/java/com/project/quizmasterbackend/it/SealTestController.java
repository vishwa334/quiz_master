package com.project.quizmasterbackend.it;

import com.project.quizmasterbackend.exceptions.ApiException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test-only routes that sit on the paths of the protocol policy table (spec 12.4) but do not exist in the product, so the sealing tests can
 * count how often a handler ran and make it fail on demand. Each path is a literal ("qmtest") that is more specific than the real controller mapping.
 */
// Exists only in the contexts of the sealing tests (they set qmtest.routes=true); every other test context has no test-only route.
@RestController
@ConditionalOnProperty(name = "qmtest.routes", havingValue = "true")
class SealTestController {

    static final AtomicInteger SUBMITS = new AtomicInteger();

    /** Row 14 (ES/ES, idempotent): counts the runs; ?status=500 fails after counting; ?conflict=1 answers 409; ?sleep=ms waits. */
    @PostMapping("/api/attempts/qmtest/submit")
    ResponseEntity<Map<String, Object>> submit(@RequestBody(required = false) Map<String, Object> body, @RequestParam(required = false) Integer status,
                                               @RequestParam(required = false) Integer sleep) throws InterruptedException {
        int n = SUBMITS.incrementAndGet();
        if (sleep != null) Thread.sleep(sleep);
        if (status != null) throw new ApiException(HttpStatus.valueOf(status), "BOOM", "Boom");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("run", n);
        out.put("echo", body);
        return ResponseEntity.status(HttpStatus.CREATED).body(out);
    }

    /** Row 12 (ES/ES, autosave): echoes the body and the path variable. */
    @PutMapping("/api/attempts/qmtest/answers/{q}")
    Map<String, Object> autosave(@PathVariable String q, @RequestBody Map<String, Object> body) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("q", q);
        out.put("echo", body);
        return out;
    }

    /** Row 35 (SIGN/SIGN, group 2): echoes JSON, content type and the query. */
    @PostMapping("/api/reports/qmtest/sign")
    Map<String, Object> sign(@RequestBody Map<String, Object> body, @RequestParam(required = false) String q) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("echo", body);
        out.put("q", q);
        return out;
    }

    @GetMapping("/api/reports/qmtest/plain")
    Map<String, Object> plain(@RequestParam(required = false) String q) {
        return Map.of("ok", true, "q", String.valueOf(q));
    }

    /** Row 35 multipart: reads the file part and one text field. */
    @PostMapping(value = "/api/reports/qmtest/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Map<String, Object> upload(@RequestParam("file") MultipartFile file, @RequestParam(value = "note", required = false) String note) throws IOException {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", file.getOriginalFilename());
        out.put("size", file.getSize());
        out.put("type", file.getContentType());
        out.put("note", note);
        out.put("sum", java.util.Arrays.hashCode(file.getBytes()));
        return out;
    }

    /** Row 16 (SIGN request, response NONE): a file the filter must not seal. */
    @GetMapping("/api/attempts/qmtest/result-card.pdf")
    ResponseEntity<byte[]> pdf() {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"card.pdf\"")
                .body("%PDF-1.4 test".getBytes());
    }

    /** Row 11 (SIGN request, ES response): a GET whose answer is locked. */
    @GetMapping("/api/attempts/qmtest")
    Map<String, Object> attempt() {
        return Map.of("attempt", "secret-payload");
    }
}
