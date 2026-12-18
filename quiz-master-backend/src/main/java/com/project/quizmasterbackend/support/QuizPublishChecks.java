package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionOption;
import com.project.quizmasterbackend.models.QuestionStatus;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.tenant.QuizActor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The checks a DRAFT quiz must pass before it can be published (pure: the caller hands over what was read from the
 * database). Every failed check is reported, keyed by the field it concerns, so the author fixes everything in one go:
 * at least one question; every question ACTIVE and valid; a duration; a window that has not already ended; pass marks
 * not above the total marks; a unique link name; a visibility and a price the owner's kind of workspace may use.
 */
public final class QuizPublishChecks {

    private QuizPublishChecks() {
    }

    /** The facts about the quiz that the checks need besides the quiz row itself. */
    public record Facts(List<Question> questions, BigDecimal totalMarks, boolean slugTakenByAnother) {
    }

    /** Field (or "questions[id]") to message; empty when the quiz can be published. */
    public static Map<String, String> failures(Quiz quiz, QuizActor.Kind owner, Facts facts, Instant now) {
        Map<String, String> fail = new LinkedHashMap<>();
        if (facts.questions().isEmpty()) fail.put("questions", "Add at least one question");
        for (Question q : facts.questions()) {
            String problem = questionProblem(q);
            if (problem != null) fail.put("questions[" + q.getQuesId() + "]", problem);
        }
        if (quiz.getDurationMinutes() == null) fail.put("durationMinutes", "Set how many minutes the exam lasts");
        if (quiz.getEndsAt() != null && !quiz.getEndsAt().isAfter(now)) fail.put("endsAt", "The exam window has already ended; move its end into the future");
        if (quiz.getPassMarks() != null && facts.totalMarks() != null && quiz.getPassMarks().compareTo(facts.totalMarks()) > 0) {
            fail.put("passMarks", "Pass marks (" + plain(quiz.getPassMarks()) + ") are more than the total marks (" + plain(facts.totalMarks()) + ")");
        }
        if (facts.slugTakenByAnother()) fail.put("slug", "This link name is used by another of your quizzes");
        if (!owner.allowedVisibility().contains(quiz.getVisibility())) fail.put("visibility", "This visibility is not available for your workspace");
        if (quiz.getPricePaise() > 0 && !owner.mayCharge()) fail.put("pricePaise", "Colleges cannot sell quizzes");
        return fail;
    }

    /** Null when the question is fine, else why not (an archived question, or one that no longer follows the per-type rules). */
    static String questionProblem(Question q) {
        if (q.getStatus() != QuestionStatus.ACTIVE) return "This question is archived; remove it or restore it";
        QuestionRules.Result r = QuestionRules.check(draftOf(q));
        if (r.ok()) return null;
        return "This question is not valid: " + String.join("; ", new ArrayList<>(r.errors().values()));
    }

    public static QuestionRules.Draft draftOf(Question q) {
        List<QuestionRules.Option> options = q.getOptions().stream().sorted(Comparator.comparingInt(QuestionOption::getPosition))
                .map(o -> new QuestionRules.Option(o.getText(), o.isCorrect())).toList();
        List<QuestionRules.Answer> answers = q.getAcceptedAnswers().stream()
                .map(a -> new QuestionRules.Answer(a.getAnswer(), a.isCaseSensitive())).toList();
        return new QuestionRules.Draft(q.getType(), q.getContent(), q.getMarks(), q.getNegativeMarks(), q.getExplanation(),
                q.getImageKey(), q.getCategoryId(), options, answers);
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
