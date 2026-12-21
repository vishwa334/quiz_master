package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.Difficulty;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.models.ReviewMode;
import com.project.quizmasterbackend.tenant.QuizActor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Field rules of a quiz's details and settings (the checks that need the quiz's questions, like pass marks, are elsewhere). */
public final class QuizRules {

    public static final int MAX_TITLE = 255;
    public static final int MAX_TEXT = 5000;
    public static final int MAX_DURATION = 600;
    public static final int MAX_ATTEMPTS = 100;
    public static final BigDecimal MAX_PASS_MARKS = BigDecimal.valueOf(100000);

    /** Everything a person can set on a quiz. A null slug means "make one from the title". */
    public record Settings(String title, String slug, String description, String instructions, Difficulty difficulty,
                           QuizVisibility visibility, Integer durationMinutes, Instant startsAt, Instant endsAt,
                           Integer maxAttempts, BigDecimal passMarks, boolean negativeMarking, boolean shuffleQuestions,
                           boolean shuffleOptions, long pricePaise, String currency, boolean holdResults,
                           boolean showGrades, ReviewMode reviewMode) {
        /** Without the hold-results setting (false): the settings of before the exam engine. */
        public Settings(String title, String slug, String description, String instructions, Difficulty difficulty,
                        QuizVisibility visibility, Integer durationMinutes, Instant startsAt, Instant endsAt,
                        Integer maxAttempts, BigDecimal passMarks, boolean negativeMarking, boolean shuffleQuestions,
                        boolean shuffleOptions, long pricePaise, String currency) {
            this(title, slug, description, instructions, difficulty, visibility, durationMinutes, startsAt, endsAt, maxAttempts,
                    passMarks, negativeMarking, shuffleQuestions, shuffleOptions, pricePaise, currency, false);
        }

        /** Without the Phase 9 settings: grades shown, full answer review (today's behaviour). */
        public Settings(String title, String slug, String description, String instructions, Difficulty difficulty,
                        QuizVisibility visibility, Integer durationMinutes, Instant startsAt, Instant endsAt,
                        Integer maxAttempts, BigDecimal passMarks, boolean negativeMarking, boolean shuffleQuestions,
                        boolean shuffleOptions, long pricePaise, String currency, boolean holdResults) {
            this(title, slug, description, instructions, difficulty, visibility, durationMinutes, startsAt, endsAt, maxAttempts,
                    passMarks, negativeMarking, shuffleQuestions, shuffleOptions, pricePaise, currency, holdResults, true, ReviewMode.FULL);
        }
    }

    private QuizRules() {
    }

    /** Cleaned settings (trimmed text, defaults filled in), or a 400 VALIDATION_FAILED listing every problem. */
    public static Settings require(Settings s, QuizActor.Kind kind) {
        Map<String, String> err = new LinkedHashMap<>();
        String title = trim(s.title());
        if (title == null) err.put("title", "Give the quiz a title");
        else if (title.length() > MAX_TITLE) err.put("title", "The title must be at most " + MAX_TITLE + " characters");
        String slug = trim(s.slug());
        if (slug != null && !QuizSlugs.valid(slug)) {
            err.put("slug", "Use 3-80 lower-case letters, digits and single hyphens");
        }
        String description = trim(s.description());
        if (description != null && description.length() > MAX_TEXT) err.put("description", "The description must be at most " + MAX_TEXT + " characters");
        String instructions = trim(s.instructions());
        if (instructions != null && instructions.length() > MAX_TEXT) err.put("instructions", "The instructions must be at most " + MAX_TEXT + " characters");

        QuizVisibility visibility = s.visibility() == null ? kind.defaultVisibility() : s.visibility();
        if (!kind.allowedVisibility().contains(visibility)) {
            err.put("visibility", "This visibility is not available for your workspace");
        }
        if (s.durationMinutes() != null && (s.durationMinutes() < 1 || s.durationMinutes() > MAX_DURATION)) {
            err.put("durationMinutes", "Duration must be 1-" + MAX_DURATION + " minutes");
        }
        if (s.startsAt() != null && s.endsAt() != null && !s.endsAt().isAfter(s.startsAt())) {
            err.put("endsAt", "The end of the exam window must be after its start");
        }
        if (s.maxAttempts() != null && (s.maxAttempts() < 1 || s.maxAttempts() > MAX_ATTEMPTS)) {
            err.put("maxAttempts", "Attempts must be 1-" + MAX_ATTEMPTS + " (leave empty for unlimited)");
        }
        BigDecimal pass = s.passMarks();
        if (pass != null && (pass.signum() < 0 || pass.compareTo(MAX_PASS_MARKS) > 0 || pass.stripTrailingZeros().scale() > 2)) {
            err.put("passMarks", "Pass marks must be 0 or more, with at most 2 decimals");
        }
        if (s.pricePaise() < 0) err.put("pricePaise", "The price cannot be negative");
        else if (s.pricePaise() > 0 && !kind.mayCharge()) err.put("pricePaise", "Colleges cannot sell quizzes");
        String currency = trim(s.currency()) == null ? "INR" : s.currency().trim().toUpperCase(java.util.Locale.ROOT);
        if (!currency.equals("INR")) err.put("currency", "Only INR is supported");
        if (!err.isEmpty()) throw new FieldValidationException(err);
        return new Settings(title, slug, description, instructions, s.difficulty() == null ? Difficulty.MEDIUM : s.difficulty(),
                visibility, s.durationMinutes(), s.startsAt(), s.endsAt(), s.maxAttempts(),
                pass == null ? null : pass.setScale(2, java.math.RoundingMode.UNNECESSARY), s.negativeMarking(),
                s.shuffleQuestions(), s.shuffleOptions(), s.pricePaise(), currency, s.holdResults(),
                s.showGrades(), s.reviewMode() == null ? ReviewMode.FULL : s.reviewMode());
    }

    private static String trim(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
