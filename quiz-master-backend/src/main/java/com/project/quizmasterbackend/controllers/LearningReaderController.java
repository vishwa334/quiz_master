package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.learning.LearningDtos;
import com.project.quizmasterbackend.learning.LearningReaderService;
import com.project.quizmasterbackend.learning.LearningSearch;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;

/**
 * Reading learning content. The public endpoints need no login and show only PUBLIC content; when a valid token is sent they also show
 * the reader's college and department content (anything the reader may not see is the same 404 as a missing item). The feed is for
 * signed-in members. A note's PDF streams from /api/learning/items/{id}/download (open to visitors for public notes unless the admin
 * requires a login).
 */
@RestController
@PreAuthorize("permitAll()")
public class LearningReaderController {

    private final LearningReaderService reader;

    public LearningReaderController(LearningReaderService reader) {
        this.reader = reader;
    }

    /** sort: latest (default) or popular. cursor is opaque: pass back nextCursor unchanged. limit 1-50. q is a full-text search. */
    @GetMapping("/api/public/learning")
    public LearningDtos.CardPage list(@RequestParam(required = false) String kind, @RequestParam(required = false) Long category,
                                      @RequestParam(required = false) String q, @RequestParam(required = false) String tag,
                                      @RequestParam(required = false) String sort, @RequestParam(required = false) String cursor,
                                      @RequestParam(required = false) Integer limit) {
        return reader.publicList(kind, category, q, tag, sort(sort), blankToNull(cursor), LearningReaderService.limit(limit));
    }

    @GetMapping("/api/public/learning/home")
    public ResponseEntity<LearningDtos.Home> home() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic()).body(reader.home());
    }

    /** The item, or {"redirectTo": "new-slug"} when the link is an old one. kind: tutorial, blog or note. */
    @GetMapping("/api/public/learning/{kind}/{slug}")
    public ResponseEntity<Object> detail(@PathVariable String kind, @PathVariable String slug, HttpServletRequest request) {
        LearningDtos.DetailOrRedirect r = reader.detail(kind, slug, request.getRemoteAddr());
        if (r.redirectTo() != null) {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("redirectTo", r.redirectTo()));
        }
        boolean open = r.detail().card().visibility() == com.project.quizmasterbackend.learning.LearningVisibility.PUBLIC;
        return ResponseEntity.ok().cacheControl(open ? CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic() : CacheControl.noStore()).body(r.detail());
    }

    /** Public content plus what is shared with the signed-in reader's college and departments. */
    @GetMapping("/api/learning/feed")
    @PreAuthorize("isAuthenticated()")
    public LearningDtos.CardPage feed(@RequestParam(required = false) String kind, @RequestParam(required = false) Long category,
                                      @RequestParam(required = false) String q, @RequestParam(required = false) String tag,
                                      @RequestParam(required = false) String sort, @RequestParam(required = false) String cursor,
                                      @RequestParam(required = false) Integer limit) {
        return reader.feed(kind, category, q, tag, sort(sort), blankToNull(cursor), LearningReaderService.limit(limit));
    }

    /** Streams the PDF of a note (never loaded into memory whole). A range request continues a download and is not counted again. */
    @GetMapping("/api/learning/items/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable long id, HttpServletRequest request) {
        LearningReaderService.Download d = reader.download(id, request.getRemoteAddr(), request.getHeader(HttpHeaders.RANGE) == null);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.filename()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(d.resource());
    }

    /**
     * The cover image of an item, with the same visibility check as the item (college and department covers are served only here, never by the
     * open media address). Public items may be cached by anyone; the others only by the reader's own browser.
     */
    @GetMapping("/api/learning/items/{id}/cover")
    public ResponseEntity<Resource> cover(@PathVariable long id) {
        LearningReaderService.Cover c = reader.cover(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(c.contentType()))
                .contentLength(c.sizeBytes())
                .cacheControl(c.open() ? CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic() : CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .body(c.resource());
    }

    private static LearningSearch.Sort sort(String s) {
        if (s == null || s.isBlank()) return LearningSearch.Sort.LATEST;
        return switch (s.trim().toLowerCase(Locale.ROOT)) {
            case "latest" -> LearningSearch.Sort.LATEST;
            case "popular" -> LearningSearch.Sort.POPULAR;
            default -> throw new IllegalArgumentException("sort must be latest or popular");
        };
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
