package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.reports.ExportService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/** "My exports": the reports the signed-in person asked for that were big enough to be prepared in the background. Only the owner sees or downloads one. */
@RestController
@RequestMapping("/api/exports")
public class ExportController {

    private final ExportService exports;

    public ExportController(ExportService exports) {
        this.exports = exports;
    }

    @GetMapping
    public CursorPage<ExportService.ExportView> list(@RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return exports.list(cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/{id}")
    public ExportService.ExportView get(@PathVariable long id) {
        return exports.get(id);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable long id) {
        ExportService.Download d = exports.download(id);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(d.format().contentType()))
                .contentLength(d.sizeBytes())
                .body(d.resource());
    }
}
