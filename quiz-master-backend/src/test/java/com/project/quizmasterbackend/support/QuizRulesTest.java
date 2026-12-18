package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.Difficulty;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.tenant.QuizActor.Kind;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuizRulesTest {

    static QuizRules.Settings settings(String title, String slug, QuizVisibility visibility, Integer duration, Instant from, Instant to, long price) {
        return new QuizRules.Settings(title, slug, null, null, null, visibility, duration, from, to, null, null, false, false, false, price, null);
    }

    static java.util.Map<String, String> errors(QuizRules.Settings s, Kind kind) {
        try {
            QuizRules.require(s, kind);
            return java.util.Map.of();
        } catch (FieldValidationException e) {
            return e.getFields();
        }
    }

    @Test
    void defaultsAreFilledPerKindOfOwner() {
        QuizRules.Settings college = QuizRules.require(settings(" Algebra ", null, null, 30, null, null, 0), Kind.COLLEGE);
        assertThat(college.title()).isEqualTo("Algebra");
        assertThat(college.visibility()).isEqualTo(QuizVisibility.ORGANISATION);
        assertThat(college.difficulty()).isEqualTo(Difficulty.MEDIUM);
        assertThat(college.currency()).isEqualTo("INR");
        assertThat(QuizRules.require(settings("A quiz", null, null, null, null, null, 0), Kind.CREATOR).visibility()).isEqualTo(QuizVisibility.PRIVATE);
        assertThat(QuizRules.require(settings("A quiz", null, null, null, null, null, 0), Kind.PLATFORM).visibility()).isEqualTo(QuizVisibility.PLATFORM_MEMBERS);
    }

    @Test
    void visibilityAndPriceDependOnWhoOwnsTheQuiz() {
        assertThat(errors(settings("Quiz", null, QuizVisibility.PLATFORM_MEMBERS, null, null, null, 0), Kind.COLLEGE)).containsKey("visibility");
        assertThat(errors(settings("Quiz", null, QuizVisibility.ORGANISATION, null, null, null, 0), Kind.CREATOR)).containsKey("visibility");
        assertThat(errors(settings("Quiz", null, QuizVisibility.ORGANISATION, null, null, null, 0), Kind.PLATFORM)).containsKey("visibility");
        assertThat(errors(settings("Quiz", null, null, null, null, null, 100), Kind.COLLEGE)).containsKey("pricePaise");
        assertThat(errors(settings("Quiz", null, null, null, null, null, 100), Kind.CREATOR)).isEmpty();
        assertThat(errors(settings("Quiz", null, null, null, null, null, -1), Kind.CREATOR)).containsKey("pricePaise");
    }

    @Test
    void titleSlugDurationAndWindowAreChecked() {
        assertThat(errors(settings(" ", null, null, null, null, null, 0), Kind.COLLEGE)).containsKey("title");
        assertThat(errors(settings("x".repeat(256), null, null, null, null, null, 0), Kind.COLLEGE)).containsKey("title");
        assertThat(errors(settings("Quiz", "Bad_Slug", null, null, null, null, 0), Kind.COLLEGE)).containsKey("slug");
        assertThat(errors(settings("Quiz", "good-slug-1", null, null, null, null, 0), Kind.COLLEGE)).isEmpty();
        assertThat(errors(settings("Quiz", null, null, 0, null, null, 0), Kind.COLLEGE)).containsKey("durationMinutes");
        assertThat(errors(settings("Quiz", null, null, 601, null, null, 0), Kind.COLLEGE)).containsKey("durationMinutes");
        Instant t = Instant.parse("2027-01-02T10:00:00Z");
        assertThat(errors(settings("Quiz", null, null, null, t, t, 0), Kind.COLLEGE)).containsKey("endsAt");
        assertThat(errors(settings("Quiz", null, null, null, t, t.plusSeconds(60), 0), Kind.COLLEGE)).isEmpty();
        assertThat(errors(settings("Quiz", null, null, null, t, null, 0), Kind.COLLEGE)).isEmpty();
        assertThat(errors(new QuizRules.Settings("Quiz", null, null, null, null, null, null, null, null, 0, new BigDecimal("-1"), false, false, false, 0, "USD"), Kind.COLLEGE))
                .containsKeys("maxAttempts", "passMarks", "currency");
    }

    @Test
    void slugsAreMadeFromTheTitleAndMadeUnique() {
        assertThat(QuizSlugs.base("Algebra: Basics & More!")).isEqualTo("algebra-basics-more");
        assertThat(QuizSlugs.base("??")).isEqualTo("quiz");
        assertThat(QuizSlugs.base("ab")).isEqualTo("quiz");
        assertThat(QuizSlugs.base("x".repeat(200)).length()).isLessThanOrEqualTo(70);
        java.util.Set<String> taken = java.util.Set.of("algebra", "algebra-2");
        assertThat(QuizSlugs.unique("Algebra", taken::contains)).isEqualTo("algebra-3");
        assertThat(QuizSlugs.valid("a--b")).isFalse();
        assertThat(QuizSlugs.valid("ab")).isFalse();
    }

    @Test
    void quizStatusTransitions() {
        assertThat(QuizStatus.DRAFT.canMoveTo(QuizStatus.PUBLISHED)).isTrue();
        assertThat(QuizStatus.PUBLISHED.canMoveTo(QuizStatus.DRAFT)).isTrue();
        assertThat(QuizStatus.PUBLISHED.canMoveTo(QuizStatus.ARCHIVED)).isTrue();
        assertThat(QuizStatus.ARCHIVED.canMoveTo(QuizStatus.DRAFT)).isTrue();
        assertThat(QuizStatus.ARCHIVED.canMoveTo(QuizStatus.PUBLISHED)).isFalse();
        assertThat(QuizStatus.DRAFT.canMoveTo(QuizStatus.DRAFT)).isFalse();
        assertThatThrownBy(() -> QuizStatus.ARCHIVED.requireMoveTo(QuizStatus.PUBLISHED))
                .isInstanceOf(com.project.quizmasterbackend.exceptions.ConflictException.class);
    }
}
