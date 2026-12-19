package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.QuestionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * An attempt as its student sees it. While IN_PROGRESS it carries the questions (without correct answers, accepted answers or
 * explanations) in this student's order, their saved answers, the server's clock ("serverNow") and the deadline. Afterwards
 * "questions" is empty and "result" is filled only once the result is PUBLISHED; until then resultMessage says why not.
 * resultState: IN_PROGRESS, AWAITING_EVALUATION, RESULTS_HELD or PUBLISHED.
 */
public record AttemptView(Long id, Long quizId, String quizTitle, String instructions, int attemptNo, AttemptStatus status,
                          String resultState, String resultMessage, Instant startedAt, Instant deadlineAt, Instant submittedAt,
                          Instant serverNow, Integer durationMinutes, boolean negativeMarking, boolean resumed,
                          List<Question> questions, AttemptResult result) {

    public record Question(Long id, QuestionType type, String text, String imageUrl, BigDecimal marks, BigDecimal negativeMarks,
                           int position, List<Option> options, Saved answer) {
    }

    public record Option(Long id, String text) {
    }

    /** The student's saved state for a question (null when nothing was saved yet). */
    public record Saved(List<Long> selectedOptionIds, String textAnswer, boolean markedForReview, boolean visited) {
    }
}
