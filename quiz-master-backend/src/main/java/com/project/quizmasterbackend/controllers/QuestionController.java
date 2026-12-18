package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.QuestionResponse;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.services.QuestionService;
import com.project.quizmasterbackend.services.QuizService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/question")
public class QuestionController {

    @Autowired
    private QuestionService questionService;

    @Autowired
    private QuizService quizService;

    /** Admins see the correct answer; everyone else gets the question without it. */
    static Function<Question, QuestionResponse> viewFor(Authentication auth) {
        boolean admin = auth != null && auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
        return admin ? QuestionResponse::forAdmin : QuestionResponse::forStudent;
    }

    @PostMapping("/")
    public ResponseEntity<?> addQuestion(@RequestBody Question question) {
        return ResponseEntity.ok(QuestionResponse.forAdmin(questionService.addQuestion(question)));
    }

    @GetMapping("/")
    public ResponseEntity<?> getQuestions(Authentication auth) {
        List<QuestionResponse> body = questionService.getQuestions().stream().map(viewFor(auth)).collect(Collectors.toList());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/{questionId}")
    public ResponseEntity<?> getQuestion(@PathVariable Long questionId, Authentication auth) {
        Question question = questionService.getQuestion(questionId);
        return ResponseEntity.ok(question == null ? null : viewFor(auth).apply(question));
    }

    @GetMapping(value = "/", params = "quizId")
    public ResponseEntity<?> getQuestionsByQuiz(@RequestParam Long quizId, Authentication auth) {
        Quiz quiz = quizService.getQuiz(quizId);
        if (quiz == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Quiz with id : " + quizId + ", doesn't exists");
        }
        List<QuestionResponse> body = quiz.getQuestions().stream().map(viewFor(auth)).collect(Collectors.toList());
        return ResponseEntity.ok(body);
    }

    @PutMapping("/{questionId}")
    public ResponseEntity<?> updateQuestion(@PathVariable Long questionId, @RequestBody Question question) {
        if (questionService.getQuestion(questionId) != null) {
            return ResponseEntity.ok(QuestionResponse.forAdmin(questionService.updateQuestion(question)));
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Question with id : " + String.valueOf(questionId) + ", doesn't exists");
    }

    @DeleteMapping("/{questionId}")
    public ResponseEntity<?> deleteQuestion(@PathVariable Long questionId) {
        questionService.deleteQuestion(questionId);
        return ResponseEntity.ok(true);
    }
}
