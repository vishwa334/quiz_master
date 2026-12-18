package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.QuestionRequest;
import com.project.quizmasterbackend.dto.QuizAssignmentRequest;
import com.project.quizmasterbackend.dto.QuizAssignmentResult;
import com.project.quizmasterbackend.dto.QuizAssignmentView;
import com.project.quizmasterbackend.dto.QuizQuestionView;
import com.project.quizmasterbackend.dto.QuizQuestionsRequest;
import com.project.quizmasterbackend.dto.QuizRequest;
import com.project.quizmasterbackend.dto.QuizView;
import com.project.quizmasterbackend.dto.SlugAvailabilityView;
import com.project.quizmasterbackend.dto.SlugChangeRequest;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.services.QuizAssignmentService;
import com.project.quizmasterbackend.services.QuizLifecycleService;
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
    private final QuizLifecycleService lifecycle;
    private final QuizAssignmentService assignments;

    public OrgQuizController(QuizManagementService quizzes, QuizLifecycleService lifecycle, QuizAssignmentService assignments) {
        this.quizzes = quizzes;
        this.lifecycle = lifecycle;
        this.assignments = assignments;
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

    /** Live check for the public link field of the builder; quizId (the quiz being edited) is optional. */
    @GetMapping("/public-slug-available")
    public SlugAvailabilityView publicSlugAvailable(@RequestParam String slug, @RequestParam(required = false) Long quizId) {
        return quizzes.publicSlugAvailable(slug, quizId);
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

    /** Sets or changes the public link /quiz/{slug} (a PUBLIC quiz; a change is allowed once every 30 days). */
    @PutMapping("/{id}/public-slug")
    public QuizView changePublicSlug(@PathVariable long id, @RequestBody SlugChangeRequest request) {
        return quizzes.changePublicSlug(id, request.slug());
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

    // ---------------------------------------------------------------- state machine

    @PostMapping("/{id}/publish")
    public QuizView publish(@PathVariable long id) {
        return lifecycle.publish(id);
    }

    @PostMapping("/{id}/unpublish")
    public QuizView unpublish(@PathVariable long id) {
        return lifecycle.unpublish(id);
    }

    @PostMapping("/{id}/archive")
    public QuizView archive(@PathVariable long id) {
        return lifecycle.archive(id);
    }

    @PostMapping("/{id}/restore")
    public QuizView restore(@PathVariable long id) {
        return lifecycle.restore(id);
    }

    // ---------------------------------------------------------------- assignments (college quizzes)

    @GetMapping("/{id}/assignments")
    @PreAuthorize("hasAnyAuthority('ORG_COLLEGE_ADMIN','ORG_TEACHER')")
    public CursorPage<QuizAssignmentView> assignments(@PathVariable long id, @RequestParam(required = false) Long cursor,
                                                      @RequestParam(required = false) Integer limit) {
        return assignments.list(id, cursor, CursorPaging.limit(limit));
    }

    @PostMapping("/{id}/assignments")
    @PreAuthorize("hasAnyAuthority('ORG_COLLEGE_ADMIN','ORG_TEACHER')")
    public QuizAssignmentResult assign(@PathVariable long id, @RequestBody QuizAssignmentRequest request) {
        return assignments.assign(id, request);
    }

    @DeleteMapping("/{id}/assignments/{assignmentId}")
    @PreAuthorize("hasAnyAuthority('ORG_COLLEGE_ADMIN','ORG_TEACHER')")
    public org.springframework.http.ResponseEntity<Void> unassign(@PathVariable long id, @PathVariable long assignmentId) {
        assignments.unassign(id, assignmentId);
        return org.springframework.http.ResponseEntity.noContent().build();
    }
}
