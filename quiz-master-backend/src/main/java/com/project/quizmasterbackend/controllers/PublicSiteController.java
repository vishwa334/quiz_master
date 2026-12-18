package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.PublicSitePage;
import com.project.quizmasterbackend.services.MediaService;
import com.project.quizmasterbackend.services.SiteContentService;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/** The public website's data. No login: published site content and media files only, never drafts. */
@RestController
@RequestMapping("/api/public")
public class PublicSiteController {

    private final SiteContentService siteContent;
    private final MediaService media;

    public PublicSiteController(SiteContentService siteContent, MediaService media) {
        this.siteContent = siteContent;
        this.media = media;
    }

    @GetMapping("/site-content/{page}")
    public ResponseEntity<PublicSitePage> page(@PathVariable String page) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic())
                .body(siteContent.publicPage(page));
    }

    /** Immutable: a key never points to different bytes, so browsers may cache it for a year. */
    @GetMapping("/media/{key:.+}")
    public ResponseEntity<Resource> media(@PathVariable String key) {
        MediaService.Stored file = media.load(key);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.sizeBytes())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .body(file.resource());
    }
}
