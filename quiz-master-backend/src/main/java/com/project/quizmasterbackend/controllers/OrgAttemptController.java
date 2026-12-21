package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ExamRequests;
import com.project.quizmasterbackend.dto.LiveAttemptItem;
import com.project.quizmasterbackend.dto.PublishResultsView;
import com.project.quizmasterbackend.dto.StaffAttemptDetail;
import com.project.quizmasterbackend.dto.StaffAttemptItem;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.services.AttemptStaffService;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Attempts at the caller's own organisation's quizzes, for the people who run them: college admin (all), teacher (students of
 * their departments), creator (their workspace), platform admin (platform quizzes). Anything else is a 404.
 */
@RestController
@RequestMapping("/api/org")
@PreAuthorize(OrgQuizController.STAFF)
public class OrgAttemptController {

    private final AttemptStaffService attempts;

    public OrgAttemptController(AttemptStaffService attempts) {
        this.attempts = attempts;
    }

    @GetMapping("/quizzes/{quizId}/attempts")
    public CursorPage<StaffAttemptItem> list(@PathVariable long quizId, @RequestParam(required = false) AttemptStatus status,
                                             @RequestParam(required = false) String q, @RequestParam(required = false) Long cursor,
                                             @RequestParam(required = false) Integer limit) {
        return attempts.list(quizId, status, q, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/quizzes/{quizId}/attempts/live")
    public CursorPage<LiveAttemptItem> live(@PathVariable long quizId, @RequestParam(required = false) Long cursor,
                                            @RequestParam(required = false) Integer limit) {
        return attempts.live(quizId, cursor, CursorPaging.limit(limit));
    }

    @PostMapping("/quizzes/{quizId}/results/publish")
    public PublishResultsView publish(@PathVariable long quizId, @RequestBody(required = false) ExamRequests.PublishRequest request) {
        return attempts.publish(quizId, request == null ? null : request.attemptIds());
    }

    @GetMapping("/attempts/{id}")
    public StaffAttemptDetail detail(@PathVariable long id) {
        return attempts.detail(id);
    }

    @PutMapping("/attempts/{id}/answers/{questionId}/evaluation")
    public StaffAttemptDetail evaluate(@PathVariable long id, @PathVariable long questionId, @Valid @RequestBody ExamRequests.EvaluationRequest request) {
        return attempts.evaluate(id, questionId, request);
    }
}
