package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.PublicHomeView;
import com.project.quizmasterbackend.dto.PublicQuizPage;
import com.project.quizmasterbackend.models.Difficulty;
import com.project.quizmasterbackend.services.PublicQuizSearch;
import com.project.quizmasterbackend.services.PublicQuizService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Locale;

/**
 * Public quizzes, no login: the landing page data of one quiz, the explore list and the home rows. Only PUBLISHED, PUBLIC
 * quizzes of active owners exist here; anything else is the same 404. Never any question or answer.
 */
@RestController
@RequestMapping("/api/public")
@PreAuthorize("permitAll()")
public class PublicQuizController {

    private final PublicQuizService quizzes;

    public PublicQuizController(PublicQuizService quizzes) {
        this.quizzes = quizzes;
    }

    /** The quiz, or {"redirectTo": "new-slug"} when the link is an old one. */
    @GetMapping("/quizzes/{slug}")
    public ResponseEntity<Object> quiz(@PathVariable String slug) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic())
                .body(quizzes.detail(slug));
    }

    /** sort: latest (default) or popular (attempts in the last 30 days). cursor is opaque: pass back nextCursor unchanged. limit 1-50. */
    @GetMapping("/quizzes")
    public PublicQuizPage list(@RequestParam(required = false) String q,
                               @RequestParam(required = false) Long categoryId,
                               @RequestParam(required = false) Difficulty difficulty,
                               @RequestParam(required = false) Boolean free,
                               @RequestParam(required = false) String ownerSlug,
                               @RequestParam(required = false) String sort,
                               @RequestParam(required = false) String cursor,
                               @RequestParam(required = false) Integer limit) {
        return quizzes.list(q, categoryId, difficulty, free, ownerSlug, sort(sort), blankToNull(cursor), PublicQuizService.limit(limit));
    }

    /** Featured, Popular and Latest rows (at most 8 each). */
    @GetMapping("/home/quizzes")
    public PublicHomeView home() {
        return quizzes.home();
    }

    private static PublicQuizSearch.Sort sort(String s) {
        if (s == null || s.isBlank()) return PublicQuizSearch.Sort.LATEST;
        return switch (s.trim().toLowerCase(Locale.ROOT)) {
            case "latest" -> PublicQuizSearch.Sort.LATEST;
            case "popular" -> PublicQuizSearch.Sort.POPULAR;
            default -> throw new IllegalArgumentException("sort must be latest or popular");
        };
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
