package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionOption;
import com.project.quizmasterbackend.models.QuestionStatus;
import com.project.quizmasterbackend.models.QuestionType;

/**
 * The old exam page knows one kind of question: up to four options (option1..option4), one correct, answer "optionN".
 * These helpers rebuild that shape from the question_option table and tell which questions fit it.
 */
public final class LegacyShapes {

    private LegacyShapes() {
    }

    /** ACTIVE, single-answer, at most four options at positions 1-4 and exactly one correct. */
    public static boolean compatible(Question q) {
        if (q.getStatus() != QuestionStatus.ACTIVE) return false;
        if (q.getType() != QuestionType.SINGLE_CHOICE && q.getType() != QuestionType.TRUE_FALSE) return false;
        if (q.getOptions().size() > 4) return false;
        int correct = 0;
        for (QuestionOption o : q.getOptions()) {
            if (o.getPosition() < 1 || o.getPosition() > 4) return false;
            if (o.isCorrect()) correct++;
        }
        return correct == 1;
    }

    /** Text of the option at position 1-4, or null when that slot is empty. */
    public static String optionText(Question q, int position) {
        for (QuestionOption o : q.getOptions()) if (o.getPosition() == position) return o.getText();
        return null;
    }

    /** "option1".."option4" for the correct option, or null when the question has none in the first four slots. */
    public static String answerToken(Question q) {
        for (QuestionOption o : q.getOptions()) if (o.isCorrect() && o.getPosition() >= 1 && o.getPosition() <= 4) return "option" + o.getPosition();
        return null;
    }
}
