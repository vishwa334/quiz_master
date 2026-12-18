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

    private QuestionResponse(Question q, LegacyQuizView quiz, boolean includeAnswer) {
        this.quesId = q.getQuesId();
        this.content = q.getContent();
        this.image = q.getImage();
        this.option1 = LegacyShapes.optionText(q, 1);
        this.option2 = LegacyShapes.optionText(q, 2);
        this.option3 = LegacyShapes.optionText(q, 3);
        this.option4 = LegacyShapes.optionText(q, 4);
        this.answer = includeAnswer ? LegacyShapes.answerToken(q) : null;
        this.quiz = quiz;
    }

    public static QuestionResponse forAdmin(Question q, LegacyQuizView quiz) {
        return q == null ? null : new QuestionResponse(q, quiz, true);
    }

    public static QuestionResponse forStudent(Question q, LegacyQuizView quiz) {
        return q == null ? null : new QuestionResponse(q, quiz, false);
    }
}
