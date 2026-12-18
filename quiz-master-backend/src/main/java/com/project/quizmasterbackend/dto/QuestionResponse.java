package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.support.LegacyShapes;
import lombok.Getter;

/**
 * Question as sent to the old exam and admin pages: content, four option fields and the answer ("option1".."option4"),
 * rebuilt from the question_option table. The answer is only included for admins; students never receive it (it is
 * omitted from the JSON, not sent as null).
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
    private final LegacyQuizView quiz;
    /** Marks this question carries in the quiz (the quiz's override, else the bank value); omitted when unknown. */
    private final java.math.BigDecimal marks;

    private QuestionResponse(Question q, LegacyQuizView quiz, boolean includeAnswer, java.math.BigDecimal marks) {
        this.quesId = q.getQuesId();
        this.content = q.getContent();
        this.image = q.getImage();
        this.option1 = LegacyShapes.optionText(q, 1);
        this.option2 = LegacyShapes.optionText(q, 2);
        this.option3 = LegacyShapes.optionText(q, 3);
        this.option4 = LegacyShapes.optionText(q, 4);
        this.answer = includeAnswer ? LegacyShapes.answerToken(q) : null;
        this.quiz = quiz;
        this.marks = marks;
    }

    public static QuestionResponse forAdmin(Question q, LegacyQuizView quiz) {
        return forAdmin(q, quiz, null);
    }

    public static QuestionResponse forAdmin(Question q, LegacyQuizView quiz, java.math.BigDecimal marks) {
        return q == null ? null : new QuestionResponse(q, quiz, true, marks != null ? marks : q.getMarks());
    }

    public static QuestionResponse forStudent(Question q, LegacyQuizView quiz) {
        return forStudent(q, quiz, null);
    }

    public static QuestionResponse forStudent(Question q, LegacyQuizView quiz, java.math.BigDecimal marks) {
        return q == null ? null : new QuestionResponse(q, quiz, false, marks != null ? marks : q.getMarks());
    }
}
