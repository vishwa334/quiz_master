package com.project.quizmasterbackend.support;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;

/** Marks of the old exam page: the sum of the marks of the questions answered with the correct option token. */
public final class LegacyScoring {

    /** A question of the quiz with the marks that count in this quiz and its correct token ("option2"). */
    public record Scorable(long quesId, BigDecimal marks, String correctToken) {
    }

    private LegacyScoring() {
    }

    /** Only questions of this quiz count; answers for other questions or unknown ids are ignored; null answers score 0. */
    public static BigDecimal score(Collection<Scorable> questions, Map<String, String> answers) {
        BigDecimal total = BigDecimal.ZERO;
        if (answers == null) return total;
        for (Scorable q : questions) {
            String given = answers.get(String.valueOf(q.quesId()));
            if (given != null && given.equals(q.correctToken())) total = total.add(q.marks());
        }
        return total;
    }
}
