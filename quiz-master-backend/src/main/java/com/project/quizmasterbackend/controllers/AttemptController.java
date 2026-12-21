package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.AttemptSummaryView;
import com.project.quizmasterbackend.dto.AttemptView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ExamRequests;
import com.project.quizmasterbackend.dto.SavedAnswerView;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.services.ExamEngineService;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The exam window's API (any signed-in person, on their own attempts only: someone else's attempt is a 404).
 * Start or resume, save answers, report integrity events, submit; and "my attempts" with their result state.
 */
@RestController
@PreAuthorize("isAuthenticated()")
public class AttemptController {

    private final ExamEngineService engine;

    public AttemptController(ExamEngineService engine) {
        this.engine = engine;
    }

    /** Starts a new attempt, or returns the running one (resume). */
    @PostMapping("/api/attempts")
    public AttemptView start(@RequestBody ExamRequests.StartRequest request) {
        if (request == null || request.quizId() == null) throw new FieldValidationException("quizId", "Choose a quiz");
        return engine.start(request.quizId());
    }

    @GetMapping("/api/attempts/{id}")
    public AttemptView get(@PathVariable long id) {
        return engine.get(id);
    }

    @PutMapping("/api/attempts/{id}/answers/{questionId}")
    public SavedAnswerView save(@PathVariable long id, @PathVariable long questionId, @Valid @RequestBody ExamRequests.AnswerRequest request) {
        return engine.save(id, questionId, request);
    }

    @PutMapping("/api/attempts/{id}/answers")
    public SavedAnswerView saveBatch(@PathVariable long id, @Valid @RequestBody ExamRequests.BatchRequest request) {
        return engine.saveBatch(id, request);
    }

    @PostMapping("/api/attempts/{id}/events")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void events(@PathVariable long id, @Valid @RequestBody ExamRequests.EventsRequest request) {
        engine.recordEvents(id, request);
    }

    @PostMapping("/api/attempts/{id}/submit")
    public AttemptView submit(@PathVariable long id) {
        return engine.submit(id);
    }

    @GetMapping("/api/me/attempts")
    public CursorPage<AttemptSummaryView> mine(@RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return engine.mine(cursor, CursorPaging.limit(limit));
    }
}
