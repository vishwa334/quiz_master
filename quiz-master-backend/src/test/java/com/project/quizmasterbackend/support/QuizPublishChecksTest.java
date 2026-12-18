package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionOption;
import com.project.quizmasterbackend.models.QuestionStatus;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.tenant.QuizActor;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class QuizPublishChecksTest {

    static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

    static Question single(long id) {
        Question q = new Question();
        q.setQuesId(id);
        q.setType(QuestionType.SINGLE_CHOICE);
        q.setContent("Capital of France?");
        q.getOptions().add(new QuestionOption(q, 1, "Paris", true));
        q.getOptions().add(new QuestionOption(q, 2, "Rome", false));
        return q;
    }

    static Quiz goodQuiz() {
        Quiz quiz = new Quiz();
        quiz.setDurationMinutes(20);
        quiz.setVisibility(QuizVisibility.ORGANISATION);
        return quiz;
    }

    static Map<String, String> run(Quiz quiz, QuizActor.Kind kind, List<Question> qs, String total, boolean slugTaken) {
        return QuizPublishChecks.failures(quiz, kind, new QuizPublishChecks.Facts(qs, new BigDecimal(total), slugTaken), NOW);
    }

    @Test
    void aCompleteQuizPasses() {
        assertThat(run(goodQuiz(), QuizActor.Kind.COLLEGE, List.of(single(1)), "5", false)).isEmpty();
    }

    @Test
    void everyFailureIsReportedTogether() {
        Quiz quiz = new Quiz();
        quiz.setVisibility(QuizVisibility.PLATFORM_MEMBERS);   // a college may not use it
        quiz.setPricePaise(100);                              // a college may not sell
        quiz.setEndsAt(NOW.minusSeconds(60));                 // window already over
        quiz.setPassMarks(new BigDecimal("50"));
        Question archived = single(2);
        archived.setStatus(QuestionStatus.ARCHIVED);
        Question broken = single(3);
        broken.getOptions().get(1).setCorrect(true);          // two correct answers in a single-choice question
        Map<String, String> fail = run(quiz, QuizActor.Kind.COLLEGE, List.of(archived, broken), "10", true);
        assertThat(fail.keySet()).containsExactlyInAnyOrder("questions[2]", "questions[3]", "durationMinutes", "endsAt", "passMarks",
                "slug", "visibility", "pricePaise");
        assertThat(fail.get("passMarks")).contains("50").contains("10");
    }

    @Test
    void aQuizWithNoQuestionsFails() {
        assertThat(run(goodQuiz(), QuizActor.Kind.COLLEGE, List.of(), "0", false)).containsOnlyKeys("questions");
    }

    @Test
    void anOpenEndedOrFutureWindowPasses() {
        Quiz quiz = goodQuiz();
        quiz.setStartsAt(NOW.plusSeconds(60));
        quiz.setEndsAt(NOW.plusSeconds(3600));
        assertThat(run(quiz, QuizActor.Kind.COLLEGE, List.of(single(1)), "5", false)).isEmpty();
        quiz.setEndsAt(NOW);   // ends now: not in the future
        assertThat(run(quiz, QuizActor.Kind.COLLEGE, List.of(single(1)), "5", false)).containsOnlyKeys("endsAt");
    }

    @Test
    void creatorsAndThePlatformMaySellButCollegesMayNot() {
        Quiz paid = goodQuiz();
        paid.setVisibility(QuizVisibility.PUBLIC);
        paid.setPricePaise(4900);
        assertThat(run(paid, QuizActor.Kind.CREATOR, List.of(single(1)), "5", false)).isEmpty();
        assertThat(run(paid, QuizActor.Kind.PLATFORM, List.of(single(1)), "5", false)).isEmpty();
        assertThat(run(paid, QuizActor.Kind.COLLEGE, List.of(single(1)), "5", false)).containsOnlyKeys("pricePaise");
    }

    @Test
    void passMarksEqualToTotalPasses() {
        Quiz quiz = goodQuiz();
        quiz.setPassMarks(new BigDecimal("5.00"));
        assertThat(run(quiz, QuizActor.Kind.COLLEGE, List.of(single(1)), "5", false)).isEmpty();
    }
}
