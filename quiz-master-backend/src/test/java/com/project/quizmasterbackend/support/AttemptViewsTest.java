package com.project.quizmasterbackend.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.dto.AttemptView;
import com.project.quizmasterbackend.models.AttemptAnswer;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** What a student may see of an attempt: never a correct flag, an accepted answer, an explanation, or a score before PUBLISHED. */
class AttemptViewsTest {

    static QuizAttempt attempt(AttemptStatus status) {
        ExamSnapshot.Q mc = new ExamSnapshot.Q(1, QuestionType.MULTIPLE_CHOICE, "Pick", "img.png", new BigDecimal("4"), new BigDecimal("1"), "Because A and B",
                List.of(new ExamSnapshot.Opt(11, 1, "A", true), new ExamSnapshot.Opt(12, 2, "B", true), new ExamSnapshot.Opt(13, 3, "C", false)), List.of());
        ExamSnapshot.Q sa = new ExamSnapshot.Q(2, QuestionType.SHORT_ANSWER, "Capital?", null, new BigDecimal("2"), BigDecimal.ZERO, "It is Paris",
                List.of(), List.of(new ExamSnapshot.Accepted("Paris", false)));
        QuizAttempt a = new QuizAttempt();
        a.setId(7L);
        a.setQuizId(3L);
        a.setUserId(9L);
        a.setAttemptNo(1);
        a.setStartedAt(Instant.parse("2026-12-19T10:00:00Z"));
        a.setDeadlineAt(Instant.parse("2026-12-19T10:30:00Z"));
        a.setSnapshot(new ExamSnapshot(true, null, List.of(mc, sa)));
        a.setQuestionOrder(List.of(2L, 1L));
        a.setOptionOrder(Map.of("1", List.of(13L, 11L, 12L)));
        a.setScore(new BigDecimal("6.00"));
        a.setMaxScore(new BigDecimal("6.00"));
        a.setStatus(status);
        return a;
    }

    static Quiz quiz() {
        Quiz q = new Quiz();
        q.setTitle("Quiz");
        q.setDurationMinutes(30);
        return q;
    }

    @Test
    void theRunningViewFollowsTheStudentsOrderAndLeaksNothing() throws Exception {
        AttemptAnswer saved = new AttemptAnswer();
        saved.setQuestionId(1L);
        saved.setSelectedOptionIds(List.of(11L));
        AttemptView v = AttemptViews.student(attempt(AttemptStatus.IN_PROGRESS), quiz(), List.of(saved), true, Instant.parse("2026-12-19T10:05:00Z"));
        assertThat(v.questions()).extracting(AttemptView.Question::id).containsExactly(2L, 1L);
        assertThat(v.questions().get(1).options()).extracting(AttemptView.Option::id).containsExactly(13L, 11L, 12L);
        assertThat(v.questions().get(1).answer().selectedOptionIds()).containsExactly(11L);
        assertThat(v.questions().get(1).imageUrl()).isEqualTo("/api/public/media/img.png");
        assertThat(v.result()).isNull();
        JsonNode json = new ObjectMapper().findAndRegisterModules().valueToTree(v);
        String text = json.toString();
        for (String secret : new String[]{"correct", "Correct", "acceptedAnswers", "explanation", "Because A and B", "It is Paris", "Paris", "autoMarks", "score"}) {
            assertThat(text).as("must not contain %s", secret).doesNotContain(secret);
        }
    }

    @Test
    void noScoreUntilPublishedAndTheMessagesSayWhy() {
        for (AttemptStatus s : new AttemptStatus[]{AttemptStatus.SUBMITTED, AttemptStatus.EVALUATED}) {
            AttemptView v = AttemptViews.student(attempt(s), quiz(), List.of(), false, Instant.now());
            assertThat(v.result()).as(s.name()).isNull();
            assertThat(v.questions()).isEmpty();
        }
        assertThat(AttemptViews.resultMessage(AttemptStatus.SUBMITTED)).isEqualTo("Awaiting evaluation");
        assertThat(AttemptViews.resultMessage(AttemptStatus.EVALUATED)).isEqualTo("Results held");
        assertThat(AttemptViews.resultState(AttemptStatus.EVALUATED)).isEqualTo("RESULTS_HELD");
        assertThat(AttemptViews.summary(attempt(AttemptStatus.EVALUATED), quiz()).result()).isNull();
        AttemptView done = AttemptViews.student(attempt(AttemptStatus.PUBLISHED), quiz(), List.of(), false, Instant.now());
        assertThat(done.result().score()).isEqualByComparingTo("6.00");
        assertThat(done.resultState()).isEqualTo("PUBLISHED");
    }

    @Test
    void theNegativeMarksShowOnlyWhenTheQuizHasNegativeMarking() {
        QuizAttempt a = attempt(AttemptStatus.IN_PROGRESS);
        a.setSnapshot(new ExamSnapshot(false, null, a.getSnapshot().questions()));
        assertThat(AttemptViews.student(a, quiz(), List.of(), false, Instant.now()).questions().get(1).negativeMarks()).isEqualByComparingTo("0");
        assertThat(AttemptViews.student(attempt(AttemptStatus.IN_PROGRESS), quiz(), List.of(), false, Instant.now()).questions().get(1).negativeMarks()).isEqualByComparingTo("1");
    }
}
