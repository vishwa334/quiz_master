package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.QuestionType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What a student may save for one question of an attempt (pure). The options must be options of that question (as frozen in
 * the attempt), single-answer questions take at most one, text answers are limited in length and never contain NUL
 * characters (the database refuses them). A violation is a 400 VALIDATION_FAILED naming the field.
 */
public final class AnswerRules {

    public static final int MAX_SHORT_TEXT = 1000;
    public static final int MAX_TEXT = 10000;

    private AnswerRules() {
    }

    /** The cleaned answer: distinct option ids in the order sent, and the text (null when absent or empty). */
    public record Clean(List<Long> selectedOptionIds, String text) {
        public boolean blank() {
            return selectedOptionIds.isEmpty() && (text == null || text.isBlank());
        }
    }

    /** @param prefix text put before the field name in the error, for example "answers[3]." (may be empty) */
    public static Clean clean(ExamSnapshot.Q q, List<Long> selected, String text, String prefix) {
        List<Long> ids = selected == null ? List.of() : new ArrayList<>(new LinkedHashSet<>(selected));
        String t = text == null ? null : text.replace("\u0000", "");
        if (t != null && t.isEmpty()) t = null;
        if (q.type().hasOptions()) {
            if (t != null && !t.isBlank()) throw new FieldValidationException(prefix + "textAnswer", "This question is answered by choosing an option");
            Set<Long> valid = q.options().stream().map(ExamSnapshot.Opt::id).collect(Collectors.toSet());
            for (Long id : ids) {
                if (id == null || !valid.contains(id)) throw new FieldValidationException(prefix + "selectedOptionIds", "Choose only options of this question");
            }
            if (q.type() != QuestionType.MULTIPLE_CHOICE && ids.size() > 1) {
                throw new FieldValidationException(prefix + "selectedOptionIds", "Choose one option only");
            }
            return new Clean(ids, null);
        }
        if (!ids.isEmpty()) throw new FieldValidationException(prefix + "selectedOptionIds", "This question is answered in writing");
        int max = q.type() == QuestionType.SHORT_ANSWER ? MAX_SHORT_TEXT : MAX_TEXT;
        if (t != null && t.length() > max) throw new FieldValidationException(prefix + "textAnswer", "The answer must be at most " + max + " characters");
        return new Clean(List.of(), t);
    }
}
