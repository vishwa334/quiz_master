package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.AttemptEventType;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.models.SubmitReason;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * One attempt for the people who mark it: every question as it was when the attempt started (with the correct options and
 * accepted answers), what the student answered, the marks, and the integrity timeline. Never shown to students.
 */
public record StaffAttemptDetail(Long id, Long quizId, String quizTitle, int attemptNo, StaffAttemptItem.StudentRef student,
                                 AttemptStatus status, SubmitReason submitReason, Instant startedAt, Instant deadlineAt,
                                 Instant submittedAt, Instant evaluatedAt, Instant publishedAt, BigDecimal score, BigDecimal maxScore,
                                 Boolean passed, Integer correctCount, Integer incorrectCount, Integer attemptedCount,
                                 Integer unattemptedCount, Integer pendingCount, Integer timeTakenSeconds, boolean negativeMarking,
                                 List<Answer> answers, int eventCount, int integrityCount, Map<AttemptEventType, Long> eventSummary,
                                 List<Event> events) {

    public record Answer(Long questionId, int position, QuestionType type, String text, String imageUrl, BigDecimal marks,
                         BigDecimal negativeMarks, String explanation, List<Option> options, List<Accepted> acceptedAnswers,
                         List<Long> selectedOptionIds, String textAnswer, boolean markedForReview, boolean visited,
                         BigDecimal autoMarks, BigDecimal awardedMarks, BigDecimal finalMarks, Boolean correct,
                         boolean needsEvaluation, String evaluatorComment, Long evaluatedBy, Instant evaluatedAt) {
    }

    public record Option(Long id, String text, boolean correct, boolean selected) {
    }

    public record Accepted(String answer, boolean caseSensitive) {
    }

    public record Event(AttemptEventType type, Instant occurredAt, String details) {
    }
}
