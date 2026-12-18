package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ExamCardView;
import com.project.quizmasterbackend.services.MyExamsService;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.QuizAccessPolicy.WindowState;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in person's own exams: assigned college quizzes and platform quizzes, by exam window state. */
@RestController
@RequestMapping("/api/me/exams")
@PreAuthorize("isAuthenticated()")
public class MyExamsController {

    private final MyExamsService exams;

    public MyExamsController(MyExamsService exams) {
        this.exams = exams;
    }

    @GetMapping
    public CursorPage<ExamCardView> list(@RequestParam(required = false) WindowState state,
                                         @RequestParam(required = false) Long cursor,
                                         @RequestParam(required = false) Integer limit) {
        return exams.list(state, cursor, CursorPaging.limit(limit));
    }
}
