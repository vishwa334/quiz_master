package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.QuestionType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The per-type rules of a question, in one place (API, CSV import and the legacy endpoints all use it).
 * SINGLE_CHOICE: 2-10 options, exactly one correct. MULTIPLE_CHOICE: 2-10 options, at least one correct.
 * TRUE_FALSE: exactly the options True and False, exactly one correct. SHORT_ANSWER: 1-10 accepted answers, no options.
 * DESCRIPTIVE: no options and no answers. Text is trimmed; problems are keyed by field path ("options[1].text").
 */
public final class QuestionRules {

    public static final BigDecimal DEFAULT_MARKS = BigDecimal.valueOf(5);
    public static final BigDecimal MAX_MARKS = BigDecimal.valueOf(1000);
    public static final int MAX_CONTENT = 5000;
    public static final int MAX_OPTION = 1000;
    public static final int MAX_ANSWER = 255;
    public static final int MAX_EXPLANATION = 2000;
    public static final int MIN_OPTIONS = 2;
    public static final int MAX_OPTIONS = 10;
    public static final int MAX_ACCEPTED_ANSWERS = 10;

    public record Option(String text, boolean correct) {
    }

    public record Answer(String answer, boolean caseSensitive) {
    }

    /** A question as typed by a person or read from a file. Null lists are empty; null marks mean the defaults. */
    public record Draft(QuestionType type, String content, BigDecimal marks, BigDecimal negativeMarks, String explanation,
                        String imageKey, Long categoryId, List<Option> options, List<Answer> acceptedAnswers) {
    }

    /** clean is null when errors is not empty. */
    public record Result(Draft clean, Map<String, String> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    private QuestionRules() {
    }

    /** The cleaned draft, or a 400 VALIDATION_FAILED listing every problem. */
    public static Draft require(Draft raw) {
        Result r = check(raw);
        if (!r.ok()) throw new FieldValidationException(r.errors());
        return r.clean();
    }

    public static Result check(Draft d) {
        Map<String, String> err = new LinkedHashMap<>();
        QuestionType type = d.type();
        if (type == null) {
            err.put("type", "Choose a question type");
            return new Result(null, err);
        }
        String content = trim(d.content());
        if (content == null) err.put("content", "Write the question");
        else if (content.length() > MAX_CONTENT) err.put("content", "The question must be at most " + MAX_CONTENT + " characters");

        BigDecimal marks = d.marks() == null ? DEFAULT_MARKS : d.marks();
        if (marks.signum() <= 0 || marks.compareTo(MAX_MARKS) > 0 || marks.stripTrailingZeros().scale() > 2) {
            err.put("marks", "Marks must be above 0 and at most 1000, with at most 2 decimals");
        }
        BigDecimal negative = d.negativeMarks() == null ? BigDecimal.ZERO : d.negativeMarks();
        if (negative.signum() < 0 || negative.compareTo(MAX_MARKS) > 0 || negative.stripTrailingZeros().scale() > 2) {
            err.put("negativeMarks", "Negative marks must be 0 or more and at most 1000, with at most 2 decimals");
        }
        String explanation = trim(d.explanation());
        if (explanation != null && explanation.length() > MAX_EXPLANATION) {
            err.put("explanation", "The explanation must be at most " + MAX_EXPLANATION + " characters");
        }
        String imageKey = trim(d.imageKey());
        if (imageKey != null && imageKey.length() > 200) err.put("imageKey", "Unknown image");

        List<Option> options = new ArrayList<>();
        List<Answer> answers = new ArrayList<>();
        if (type.hasOptions()) {
            if (d.acceptedAnswers() != null && !d.acceptedAnswers().isEmpty()) {
                err.put("acceptedAnswers", "Only a short-answer question has accepted answers");
            }
            checkOptions(type, d.options(), options, err);
        } else {
            if (d.options() != null && !d.options().isEmpty()) {
                err.put("options", type == QuestionType.SHORT_ANSWER
                        ? "A short-answer question has no options; list the accepted answers instead"
                        : "A descriptive question has no options");
            }
            if (type == QuestionType.SHORT_ANSWER) checkAnswers(d.acceptedAnswers(), answers, err);
            else if (d.acceptedAnswers() != null && !d.acceptedAnswers().isEmpty()) {
                err.put("acceptedAnswers", "A descriptive question has no accepted answers");
            }
        }
        if (!err.isEmpty()) return new Result(null, err);
        return new Result(new Draft(type, content, marks.setScale(2, java.math.RoundingMode.UNNECESSARY),
                negative.setScale(2, java.math.RoundingMode.UNNECESSARY), explanation, imageKey, d.categoryId(), options, answers), err);
    }

    private static void checkOptions(QuestionType type, List<Option> given, List<Option> out, Map<String, String> err) {
        List<Option> list = given == null ? List.of() : given;
        if (type == QuestionType.TRUE_FALSE) {
            Boolean trueCorrect = null;
            Boolean falseCorrect = null;
            if (list.size() == 2) {
                for (Option o : list) {
                    String t = o == null || o.text() == null ? "" : o.text().trim().toLowerCase(Locale.ROOT);
                    if (t.equals("true") && trueCorrect == null) trueCorrect = o.correct();
                    else if (t.equals("false") && falseCorrect == null) falseCorrect = o.correct();
                }
            }
            if (trueCorrect == null || falseCorrect == null) {
                err.put("options", "A true/false question has exactly two options: True and False");
            } else if (trueCorrect == falseCorrect) {
                err.put("options", "Mark exactly one option as correct");
            } else {
                out.add(new Option("True", trueCorrect));
                out.add(new Option("False", falseCorrect));
            }
            return;
        }
        if (list.size() < MIN_OPTIONS || list.size() > MAX_OPTIONS) {
            err.put("options", "Give between " + MIN_OPTIONS + " and " + MAX_OPTIONS + " options");
            return;
        }
        int correct = 0;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            Option o = list.get(i);
            String text = o == null ? null : trim(o.text());
            if (text == null) {
                err.put("options[" + i + "].text", "Write the option text");
                continue;
            }
            if (text.length() > MAX_OPTION) {
                err.put("options[" + i + "].text", "An option must be at most " + MAX_OPTION + " characters");
                continue;
            }
            if (!seen.add(text.toLowerCase(Locale.ROOT))) err.put("options[" + i + "].text", "This option repeats another one");
            if (o.correct()) correct++;
            out.add(new Option(text, o.correct()));
        }
        if (err.keySet().stream().anyMatch(k -> k.startsWith("options["))) return;
        if (type == QuestionType.SINGLE_CHOICE && correct != 1) err.put("options", "Mark exactly one option as correct");
        if (type == QuestionType.MULTIPLE_CHOICE && correct < 1) err.put("options", "Mark at least one option as correct");
    }

    private static void checkAnswers(List<Answer> given, List<Answer> out, Map<String, String> err) {
        List<Answer> list = given == null ? List.of() : given;
        if (list.isEmpty() || list.size() > MAX_ACCEPTED_ANSWERS) {
            err.put("acceptedAnswers", "Give between 1 and " + MAX_ACCEPTED_ANSWERS + " accepted answers");
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            Answer a = list.get(i);
            String text = a == null ? null : trim(a.answer());
            if (text == null) err.put("acceptedAnswers[" + i + "].answer", "Write the accepted answer");
            else if (text.length() > MAX_ANSWER) err.put("acceptedAnswers[" + i + "].answer", "An answer must be at most " + MAX_ANSWER + " characters");
            else out.add(new Answer(text, a.caseSensitive()));
        }
    }

    private static String trim(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
