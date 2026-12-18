package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizResult;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.services.QuizResultService;
import com.project.quizmasterbackend.services.QuizService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/quizResult")
public class QuizResultController {

    /** Unchanged business rule: 5 marks per correct answer. Moves to quiz settings in roadmap Phase 6. */
    static final float MARKS_PER_QUESTION = 5;

    @Autowired
    private QuizService quizService;

    @Autowired
    private QuizResultService quizResultService;

    /**
     * Counts correct answers, only for questions that belong to this quiz.
     * Answers for other quizzes' questions or unknown ids are ignored.
     */
    static int countCorrect(Quiz quiz, Map<String, String> answers) {
        if (answers == null) return 0;
        int correct = 0;
        for (Question q : quiz.getQuestions()) {
            String given = answers.get(String.valueOf(q.getQuesId()));
            if (given != null && given.equals(q.getAnswer())) correct++;
        }
        return correct;
    }

    /**
     * userId is still accepted so the current frontend keeps working, but it is ignored:
     * the result is always recorded for the signed-in user.
     */
    @PostMapping(value = "/submit", params = {"quizId"})
    public ResponseEntity<?> submitQuiz(@AuthenticationPrincipal User currentUser,
                                        @RequestParam(required = false) Long userId,
                                        @RequestParam Long quizId,
                                        @RequestBody(required = false) HashMap<String, String> answers) {
        Quiz quiz = quizService.getQuiz(quizId);
        QuizResult quizResult = new QuizResult();
        quizResult.setUserId(currentUser.getUserId());
        quizResult.setQuiz(quiz);
        quizResult.setTotalObtainedMarks(countCorrect(quiz, answers) * MARKS_PER_QUESTION);
        final ZonedDateTime now = ZonedDateTime.now(ZoneId.of("Asia/Kolkata"));
        quizResult.setAttemptDatetime(now.toLocalDate().toString() + " " + now.toLocalTime().toString().substring(0, 8));
        quizResultService.addQuizResult(quizResult);
        return ResponseEntity.ok(quizResult);
    }

    /** Students always get their own results; an admin may look up any user. */
    @GetMapping(value = "/", params = "userId")
    public ResponseEntity<?> getQuizResults(@AuthenticationPrincipal User currentUser, @RequestParam Long userId) {
        boolean admin = currentUser.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
        Long effectiveUserId = admin ? userId : currentUser.getUserId();
        List<QuizResult> quizResultsList = quizResultService.getQuizResultsByUser(effectiveUserId);
        Collections.reverse(quizResultsList);
        return ResponseEntity.ok(quizResultsList);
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
            return ResponseEntity.ok(quizResultsList);
        }
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("limit must be 1-100");
        }
        return ResponseEntity.ok(quizResultService.getQuizResultsPage(cursor, limit));
    }
}
