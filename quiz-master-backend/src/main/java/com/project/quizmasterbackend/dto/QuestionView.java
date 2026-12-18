package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.QuestionStatus;
import com.project.quizmasterbackend.models.QuestionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A question for staff (correct answers included; students never get this view). editable: the caller may change it now
 * (author or manager); quizCount / inPublishedQuiz tell where it is used (a question in a published quiz cannot be edited).
 */
public record QuestionView(Long id, QuestionType type, String content, BigDecimal marks, BigDecimal negativeMarks,
                           String explanation, String imageKey, Long categoryId, String categoryTitle, QuestionStatus status,
                           List<OptionView> options, List<AcceptedAnswerView> acceptedAnswers, Long createdBy,
                           String createdByName, Long ownerOrganisationId, Instant createdAt, Instant updatedAt,
                           boolean editable, int quizCount, boolean inPublishedQuiz) {

    public record OptionView(int position, String text, boolean correct) {
    }

    public record AcceptedAnswerView(String answer, boolean caseSensitive) {
    }
}
