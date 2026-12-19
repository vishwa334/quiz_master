package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.models.ReviewMode;

import java.math.BigDecimal;
import java.util.List;

/**
 * A student's review of a published attempt, built from the attempt's frozen snapshot only. MY_ANSWERS shows the question, the
 * student's own answer, the marks and the evaluator's comment; FULL adds which options are correct, the accepted answers and the
 * explanation (those fields are absent, not null, in MY_ANSWERS).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReviewView(Long attemptId, String quizTitle, ReviewMode reviewMode, BigDecimal score, BigDecimal maxScore,
                         List<Question> questions) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Question(Long questionId, int position, QuestionType type, String text, String imageUrl, BigDecimal maxMarks,
                           BigDecimal marksAwarded, boolean answered, List<Option> options, String textAnswer, String evaluatorComment,
                           Boolean correct, List<String> acceptedAnswers, String explanation) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Option(Long id, String text, boolean selected, Boolean correct) {
    }
}
