package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.MyQuizStatusView;
import com.project.quizmasterbackend.services.PublicQuizService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the signed-in person can do with a public quiz (attempts used, whether Start works, why not). */
@RestController
@RequestMapping("/api/me/quizzes")
@PreAuthorize("isAuthenticated()")
public class MyQuizController {

    private final PublicQuizService quizzes;

    public MyQuizController(PublicQuizService quizzes) {
        this.quizzes = quizzes;
    }

    @GetMapping("/{slug}/status")
    public MyQuizStatusView status(@PathVariable String slug) {
        return quizzes.myStatus(slug);
    }
}
