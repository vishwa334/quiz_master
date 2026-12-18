package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.QuizView;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.services.AdminQuizService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Read-only list of every quiz of every organisation, for the platform admin. */
@RestController
@RequestMapping("/api/admin/quizzes")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminQuizController {

    private final AdminQuizService quizzes;

    public AdminQuizController(AdminQuizService quizzes) {
        this.quizzes = quizzes;
    }

    @GetMapping
    public CursorPage<QuizView> list(@RequestParam(required = false) OrganisationType ownerType,
                                     @RequestParam(required = false) Long ownerId,
                                     @RequestParam(required = false) QuizStatus status,
                                     @RequestParam(required = false) String q,
                                     @RequestParam(required = false) Long cursor,
                                     @RequestParam(required = false) Integer limit) {
        return quizzes.list(ownerType, ownerId, status, q, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/{id}")
    public QuizView get(@PathVariable long id) {
        return quizzes.get(id);
    }
}
