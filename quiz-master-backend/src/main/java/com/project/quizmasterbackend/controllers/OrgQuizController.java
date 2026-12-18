package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.QuestionRequest;
import com.project.quizmasterbackend.dto.QuizQuestionView;
import com.project.quizmasterbackend.dto.QuizQuestionsRequest;
import com.project.quizmasterbackend.dto.QuizRequest;
import com.project.quizmasterbackend.dto.QuizView;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.services.QuizManagementService;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Quizzes of the caller's own organisation: a college admin or teacher (their college), a creator (their workspace) or the
 * platform admin (the platform organisation). The organisation comes from the token; another organisation's id is a 404.
 */
@RestController
@RequestMapping("/api/org/quizzes")
@PreAuthorize(OrgQuizController.STAFF)
public class OrgQuizController {

    static final String STAFF = "hasAnyAuthority('ADMIN','ORG_COLLEGE_ADMIN','ORG_TEACHER','ORG_CREATOR')";

    private final QuizManagementService quizzes;

    public OrgQuizController(QuizManagementService quizzes) {
        this.quizzes = quizzes;
    }

    @GetMapping
    public CursorPage<QuizView> list(@RequestParam(required = false) QuizStatus status,
                                     @RequestParam(required = false) QuizVisibility visibility,
                                     @RequestParam(required = false) Long categoryId,
                                     @RequestParam(required = false) String q,
                                     @RequestParam(required = false, defaultValue = "false") boolean mine,
                                     @RequestParam(required = false) Long cursor,
                                     @RequestParam(required = false) Integer limit) {
        return quizzes.list(status, visibility, categoryId, q, mine, cursor, CursorPaging.limit(limit));
    }

    @PostMapping
    public QuizView create(@Valid @RequestBody QuizRequest request) {
        return quizzes.create(request);
    }

    @GetMapping("/{id}")
    public QuizView get(@PathVariable long id) {
        return quizzes.get(id);
    }

    @PutMapping("/{id}")
    public QuizView update(@PathVariable long id, @Valid @RequestBody QuizRequest request) {
        return quizzes.update(id, request);
    }

    @PostMapping("/{id}/duplicate")
    public QuizView duplicate(@PathVariable long id) {
        return quizzes.duplicate(id);
    }

    @GetMapping("/{id}/questions")
    public List<QuizQuestionView> questions(@PathVariable long id) {
        return quizzes.questionsOf(id);
    }

    @PutMapping("/{id}/questions")
    public List<QuizQuestionView> setQuestions(@PathVariable long id, @Valid @RequestBody QuizQuestionsRequest request) {
        return quizzes.setQuestions(id, request);
    }

    @PostMapping("/{id}/questions/new")
    public QuizQuestionView addNewQuestion(@PathVariable long id, @Valid @RequestBody QuestionRequest request) {
        return quizzes.addNewQuestion(id, request);
    }
}
