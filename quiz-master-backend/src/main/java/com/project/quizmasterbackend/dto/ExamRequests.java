package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.AttemptEventType;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** The request bodies of the exam engine (student side) and of marking and publishing (staff side). */
public final class ExamRequests {

    private ExamRequests() {
    }

    /** POST /api/attempts */
    public record StartRequest(Long quizId) {
    }

    /** PUT /api/attempts/{id}/answers/{questionId}: the whole saved state of one question (a missing field means empty / false). */
    public record AnswerRequest(List<Long> selectedOptionIds, @Size(max = 10000) String textAnswer, Boolean markedForReview, Boolean visited) {
    }

    /** One entry of the offline catch-up batch. */
    public record BatchAnswer(Long questionId, List<Long> selectedOptionIds, @Size(max = 10000) String textAnswer, Boolean markedForReview, Boolean visited) {
    }

    /** PUT /api/attempts/{id}/answers: up to 200 answers in one call. */
    public record BatchRequest(List<BatchAnswer> answers) {
    }

    public record EventInput(AttemptEventType type, @Size(max = 500) String details) {
    }

    /** POST /api/attempts/{id}/events: up to 50 events in one call. */
    public record EventsRequest(List<EventInput> events) {
    }

    /** PUT /api/org/attempts/{id}/answers/{questionId}/evaluation */
    public record EvaluationRequest(BigDecimal awardedMarks, @Size(max = 2000) String comment) {
    }

    /** POST /api/org/quizzes/{id}/results/publish: the attempts to publish, or none for every evaluated attempt you may see. */
    public record PublishRequest(List<Long> attemptIds) {
    }

    /** POST /api/org/quizzes/{id}/certificates: the attempts to issue certificates for (1 to 500). */
    public record IssueCertificatesRequest(List<Long> attemptIds) {
    }
}
