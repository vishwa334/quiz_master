package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;
import lombok.Getter;

/**
 * Question as sent to the browser. The answer is only included for admins;
 * students never receive it (it is omitted from the JSON, not sent as null).
 */
@Getter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class QuestionResponse {
    private final Long quesId;
    private final String content;
    private final String image;
    private final String option1;
    private final String option2;
    private final String option3;
    private final String option4;
    private final String answer;
    private final Quiz quiz;

    private QuestionResponse(Question q, boolean includeAnswer) {
        this.quesId = q.getQuesId();
        this.content = q.getContent();
        this.image = q.getImage();
        this.option1 = q.getOption1();
        this.option2 = q.getOption2();
        this.option3 = q.getOption3();
        this.option4 = q.getOption4();
        this.answer = includeAnswer ? q.getAnswer() : null;
        this.quiz = q.getQuiz();
    }

    public static QuestionResponse forAdmin(Question q) {
        return q == null ? null : new QuestionResponse(q, true);
    }

    public static QuestionResponse forStudent(Question q) {
        return q == null ? null : new QuestionResponse(q, false);
    }
}
