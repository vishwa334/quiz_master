package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.QuestionType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The result card of one attempt: who issued it (college or Quiz Master), the student, the exam, the score, and how to verify it.
 * state: PUBLISHED (the student's own card, final) or PREVIEW (staff looking at an evaluated attempt that is not published yet:
 * no verification code). logoUrl null means "use the Quiz Master logo" (individual creators, the platform, a college without a logo).
 * grade is null when the quiz does not show grades. Counts are null for results recorded before the exam engine existed.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ResultCardView(Long attemptId, String state, Branding branding, Student student, Exam exam, Score score,
                             String evaluatedBy, Instant publishedAt, String verificationCode, String verifyUrl, boolean showGrades) {

    public static final String PUBLISHED = "PUBLISHED";
    public static final String PREVIEW = "PREVIEW";

    public record Branding(OrganisationType type, String name, String logoUrl) {
    }

    /** registrationNo and departments only exist for college students; organisation is the college's name (null for creators and the platform). */
    public record Student(String name, String username, String registrationNo, List<String> departments, String organisation, String photoUrl) {
    }

    public record Exam(Long quizId, String title, List<String> categoryPath, int attemptNo, Instant startedAt, Instant submittedAt,
                       Integer timeTakenSeconds) {
    }

    public record Score(BigDecimal maxScore, BigDecimal obtained, BigDecimal percentage, String grade, Boolean passed, BigDecimal passMarks,
                        Integer correct, Integer incorrect, Integer unattempted, List<TypeMarks> byType) {
    }

    public record TypeMarks(QuestionType type, int questions, BigDecimal maxMarks, BigDecimal obtainedMarks) {
    }
}
