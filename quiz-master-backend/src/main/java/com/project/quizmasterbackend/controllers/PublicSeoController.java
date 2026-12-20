package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.services.SeoPageService;
import com.project.quizmasterbackend.services.SitemapService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * What crawlers and link previews see (no login, outside /api): HTML with title, description, canonical, Open Graph, Twitter
 * and JSON-LD tags for /quiz/{slug}, /creator/{slug}, /explore and /learn/{tutorial|blog|note}/{slug}; /sitemap.xml; /robots.txt. In production the web server
 * sends these paths (or just crawler and preview requests) to the backend; people keep getting the web app.
 */
@RestController
@PreAuthorize("permitAll()")
public class PublicSeoController {

    private static final MediaType HTML = new MediaType("text", "html", StandardCharsets.UTF_8);
    private static final MediaType XML = new MediaType("application", "xml", StandardCharsets.UTF_8);
    private static final MediaType TEXT = new MediaType("text", "plain", StandardCharsets.UTF_8);

    private final SeoPageService pages;
    private final SitemapService sitemap;

    public PublicSeoController(SeoPageService pages, SitemapService sitemap) {
        this.pages = pages;
        this.sitemap = sitemap;
    }

    @GetMapping("/quiz/{slug}")
    public ResponseEntity<String> quiz(@PathVariable String slug) {
        return respond(pages.quiz(slug));
    }

    @GetMapping("/creator/{slug}")
    public ResponseEntity<String> creator(@PathVariable String slug) {
        return respond(pages.creator(slug));
    }

    @GetMapping("/explore")
    public ResponseEntity<String> explore() {
        return respond(pages.explore());
    }

    @GetMapping("/learn")
    public ResponseEntity<String> learnHub() {
        return respond(pages.learningHub(null));
    }

    @GetMapping("/learn/{list}")
    public ResponseEntity<String> learnList(@PathVariable String list) {
        return respond(pages.learningHub(list));
    }

    @GetMapping("/learn/{kind}/{slug}")
    public ResponseEntity<String> learn(@PathVariable String kind, @PathVariable String slug) {
        return respond(pages.learning(kind, slug));
    }

    @GetMapping("/sitemap.xml")
    public ResponseEntity<String> sitemap() {
        return ResponseEntity.ok().contentType(XML).cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic()).body(sitemap.xml());
    }

    @GetMapping("/robots.txt")
    public ResponseEntity<String> robots() {
        return ResponseEntity.ok().contentType(TEXT).cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic()).body(sitemap.robots());
    }

    private static ResponseEntity<String> respond(SeoPageService.Page page) {
        if (page.status() == 301) {
            return ResponseEntity.status(HttpStatus.MOVED_PERMANENTLY).header(HttpHeaders.LOCATION, page.redirectTo())
                    .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic()).build();
        }
        // A page that runs the web app: it may not be framed, load plugins or change its base address; scripts and styles stay as the app needs them.
        ResponseEntity.BodyBuilder b = ResponseEntity.status(page.status()).contentType(HTML)
                .header("Content-Security-Policy", "frame-ancestors 'none'; base-uri 'self'; object-src 'none'; form-action 'self'");
        b.cacheControl(page.status() == 200 ? CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic() : CacheControl.noStore());
        return b.body(page.html());
    }
}
