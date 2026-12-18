package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.FeaturedQuizView;
import com.project.quizmasterbackend.dto.FeaturedQuizzesRequest;
import com.project.quizmasterbackend.dto.FeaturedQuizzesView;
import com.project.quizmasterbackend.services.FeaturedQuizService;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Platform admin: the quizzes pinned to the home page's Featured row. */
@RestController
@RequestMapping("/api/admin/featured-quizzes")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminFeaturedQuizController {

    private final FeaturedQuizService featured;

    public AdminFeaturedQuizController(FeaturedQuizService featured) {
        this.featured = featured;
    }

    /** The pinned quizzes in order. */
    @GetMapping
    public FeaturedQuizzesView list() {
        return featured.list();
    }

    /** Public quizzes that could be pinned (not pinned yet), newest first. */
    @GetMapping("/candidates")
    public CursorPage<FeaturedQuizView> candidates(@RequestParam(required = false) String q,
                                                   @RequestParam(required = false) Long cursor,
                                                   @RequestParam(required = false) Integer limit) {
        return featured.candidates(q, cursor, CursorPaging.limit(limit));
    }

    /** Replaces the pinned list (ordered ids, at most 12, only eligible quizzes). */
    @PutMapping
    public FeaturedQuizzesView replace(@Valid @RequestBody FeaturedQuizzesRequest request) {
        return featured.replace(request.quizIds());
    }
}
