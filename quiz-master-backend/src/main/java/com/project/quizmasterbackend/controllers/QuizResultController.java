package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.LegacyQuizView;
import com.project.quizmasterbackend.dto.LegacyResultView;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizResult;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.services.LegacyExamService;
import com.project.quizmasterbackend.services.LegacyViews;
import com.project.quizmasterbackend.services.QuizResultService;
import com.project.quizmasterbackend.services.QuizService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/quizResult")
public class QuizResultController {

    @Autowired
    private QuizService quizService;

    @Autowired
    private QuizResultService quizResultService;

    @Autowired
    private LegacyExamService exam;

    @Autowired
    private LegacyViews views;

    /**
     * userId is still accepted so the current frontend keeps working, but it is ignored:
     * the result is always recorded for the signed-in user. Marks per correct answer come from the question (5 by default).
     */
    @PostMapping(value = "/submit", params = {"quizId"})
    public ResponseEntity<?> submitQuiz(@AuthenticationPrincipal User currentUser,
                                        @RequestParam(required = false) Long userId,
                                        @RequestParam Long quizId,
                                        @RequestBody(required = false) HashMap<String, String> answers) {
        Quiz quiz = quizService.requireVisible(quizId);
        QuizResult quizResult = new QuizResult();
        quizResult.setUserId(currentUser.getUserId());
        quizResult.setQuiz(quiz);
        quizResult.setTotalObtainedMarks(exam.score(quizId, answers));
        final ZonedDateTime now = ZonedDateTime.now(ZoneId.of("Asia/Kolkata"));
        quizResult.setAttemptDatetime(now.toLocalDate().toString() + " " + now.toLocalTime().toString().substring(0, 8));
        quizResultService.addQuizResult(quizResult);
        return ResponseEntity.ok(LegacyResultView.of(quizResult, views.quiz(quiz)));
    }

    /** Students always get their own results; an admin may look up any user. */
    @GetMapping(value = "/", params = "userId")
    public ResponseEntity<?> getQuizResults(@AuthenticationPrincipal User currentUser, @RequestParam Long userId) {
        boolean admin = currentUser.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
        Long effectiveUserId = admin ? userId : currentUser.getUserId();
        List<QuizResult> quizResultsList = quizResultService.getQuizResultsByUser(effectiveUserId);
        Collections.reverse(quizResultsList);
        return ResponseEntity.ok(withQuizzes(quizResultsList));
    }

    /**
     * Without "limit": the full list, newest first (what the current admin page uses).
     * With "limit" (1-100): one page, newest first, plus "nextCursor" to pass back as "cursor" for the next page.
     */
    @GetMapping(value = "/all")
    public ResponseEntity<?> getQuizResults(@RequestParam(required = false) Integer limit,
                                            @RequestParam(required = false) Long cursor) {
        if (limit == null) {
            List<QuizResult> quizResultsList = quizResultService.getQuizResults();
            Collections.reverse(quizResultsList);
            return ResponseEntity.ok(withQuizzes(quizResultsList));
        }
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("limit must be 1-100");
        }
        CursorPage<QuizResult> page = quizResultService.getQuizResultsPage(cursor, limit);
        return ResponseEntity.ok(new CursorPage<>(withQuizzes(page.items()), page.nextCursor()));
    }

    /** The old result JSON, with each quiz's question count loaded for the whole list in one query. */
    private List<LegacyResultView> withQuizzes(List<QuizResult> results) {
        Map<Long, Quiz> distinct = new LinkedHashMap<>();
        for (QuizResult r : results) if (r.getQuiz() != null) distinct.putIfAbsent(r.getQuiz().getQuizId(), r.getQuiz());
        Map<Long, LegacyQuizView> byId = views.quizzes(new ArrayList<>(distinct.values())).stream()
                .collect(Collectors.toMap(LegacyQuizView::quizId, Function.identity()));
        return results.stream().map(r -> LegacyResultView.of(r, r.getQuiz() == null ? null : byId.get(r.getQuiz().getQuizId()))).toList();
    }
}
