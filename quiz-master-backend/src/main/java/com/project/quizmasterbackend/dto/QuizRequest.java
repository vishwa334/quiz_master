package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.Difficulty;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.models.ReviewMode;
import com.project.quizmasterbackend.support.QuizRules;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Create (POST) or replace (PUT) a quiz's details and settings; the status is never set here. On PUT, "version" (from the
 * last read) is optional: when sent and the quiz changed meanwhile the answer is 409 STALE_QUIZ. A null slug on create means
 * "make one from the title"; on PUT the slug is kept when omitted.
 */
public record QuizRequest(@Size(max = 400) String title,
                          @Size(max = 100) String slug,
                          @Size(max = 6000) String description,
                          @Size(max = 6000) String instructions,
                          Long categoryId,
                          Difficulty difficulty,
                          QuizVisibility visibility,
                          Integer durationMinutes,
                          Instant startsAt,
                          Instant endsAt,
                          Integer maxAttempts,
                          BigDecimal passMarks,
                          Boolean negativeMarking,
                          Boolean shuffleQuestions,
                          Boolean shuffleOptions,
                          Long pricePaise,
                          @Size(max = 10) String currency,
                          Long version,
                          Boolean holdResults,
                          Boolean showGrades,
                          ReviewMode reviewMode) {

    public QuizRules.Settings toSettings() {
        return new QuizRules.Settings(title, slug, description, instructions, difficulty, visibility, durationMinutes,
                startsAt, endsAt, maxAttempts, passMarks, Boolean.TRUE.equals(negativeMarking),
                Boolean.TRUE.equals(shuffleQuestions), Boolean.TRUE.equals(shuffleOptions),
                pricePaise == null ? 0 : pricePaise, currency, Boolean.TRUE.equals(holdResults),
                showGrades == null || showGrades, reviewMode == null ? ReviewMode.FULL : reviewMode);
    }
}
