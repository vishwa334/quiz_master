package com.project.quizmasterbackend.imports;

import com.project.quizmasterbackend.imports.CsvImportParser.RawRow;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionAcceptedAnswer;
import com.project.quizmasterbackend.models.QuestionOption;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.support.QuestionRules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The question CSV: columns type, question, option_1..option_10, correct, accepted_answers, marks, negative_marks,
 * explanation, category. "correct" is the option numbers (1;3) or true/false for a true/false question; accepted_answers
 * are separated by | (write \| for a literal bar). Export and import use the same format, so a file exported from the bank
 * can be imported again. Cells starting with = + - @ are exported with a leading apostrophe (CsvWriter); import removes
 * exactly that apostrophe again.
 */
public final class QuestionCsv {

    public static final String TYPE = "type";
    public static final String QUESTION = "question";
    public static final String CORRECT = "correct";
    public static final String ACCEPTED = "accepted_answers";
    public static final String MARKS = "marks";
    public static final String NEGATIVE = "negative_marks";
    public static final String EXPLANATION = "explanation";
    public static final String CATEGORY = "category";

    public static final String[] OPTION_COLUMNS = {"option_1", "option_2", "option_3", "option_4", "option_5",
            "option_6", "option_7", "option_8", "option_9", "option_10"};

    public static final List<String> ALL;
    public static final List<String> REQUIRED = List.of(TYPE, QUESTION);

    static {
        List<String> all = new ArrayList<>(List.of(TYPE, QUESTION));
        all.addAll(List.of(OPTION_COLUMNS));
        all.addAll(List.of(CORRECT, ACCEPTED, MARKS, NEGATIVE, EXPLANATION, CATEGORY));
        ALL = List.copyOf(all);
    }

    public static final CsvImportParser.Spec SPEC = new CsvImportParser.Spec(ALL, REQUIRED, QuestionCsv::canonical);

    /** A row read from the file: the draft when it is valid, otherwise the problems keyed by column name. */
    public record Parsed(QuestionRules.Draft draft, Map<String, String> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    private QuestionCsv() {
    }

    // ---------------------------------------------------------------- header

    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("question_type", TYPE), Map.entry("question_text", QUESTION), Map.entry("text", QUESTION),
            Map.entry("correct_option", CORRECT), Map.entry("correct_options", CORRECT), Map.entry("answer", CORRECT),
            Map.entry("correct_answer", CORRECT), Map.entry("accepted_answer", ACCEPTED), Map.entry("answers", ACCEPTED),
            Map.entry("negative", NEGATIVE), Map.entry("negative_mark", NEGATIVE),
            Map.entry("subject", CATEGORY), Map.entry("category_name", CATEGORY), Map.entry("mark", MARKS));

    static String canonical(String header) {
        if (header == null) return null;
        String h = header.replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT).replaceAll("[\\s\\-]+", "_");
        if (ALL.contains(h)) return h;
        if (h.matches("option[1-9]|option10")) return "option_" + h.substring(6);
        return ALIASES.get(h);
    }

    // ---------------------------------------------------------------- import

    /** Reads one row. categoryIdOf maps the category cell (title, slug or "subject/subcategory") to its id, or null when unknown. */
    public static Parsed parse(RawRow row, Function<String, Long> categoryIdOf) {
        Map<String, String> err = new LinkedHashMap<>();
        QuestionType type = typeOf(row.get(TYPE));
        if (type == null) err.put(TYPE, "Use SINGLE_CHOICE, MULTIPLE_CHOICE, TRUE_FALSE, SHORT_ANSWER or DESCRIPTIVE");

        // Options: option_N cells that are filled, remembering their column number (the "correct" cell counts columns).
        List<Integer> columnNo = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < OPTION_COLUMNS.length; i++) {
            String t = undoNeutralising(row.get(OPTION_COLUMNS[i]));
            if (!t.isEmpty()) {
                columnNo.add(i + 1);
                texts.add(t);
            }
        }
        String correctCell = row.get(CORRECT).trim();
        Set<Integer> correctColumns = new LinkedHashSet<>();
        Boolean trueFalseAnswer = null;
        if (type == QuestionType.TRUE_FALSE && (correctCell.equalsIgnoreCase("true") || correctCell.equalsIgnoreCase("false"))) {
            trueFalseAnswer = correctCell.equalsIgnoreCase("true");
        } else if (!correctCell.isEmpty() && type != null && type.hasOptions()) {
            for (String token : correctCell.split("[;|,\\s]+")) {
                if (token.isEmpty()) continue;
                try {
                    int n = Integer.parseInt(token);
                    if (!columnNo.contains(n)) err.put(CORRECT, "Option " + n + " is empty or does not exist");
                    else correctColumns.add(n);
                } catch (NumberFormatException e) {
                    err.put(CORRECT, "Write the numbers of the correct options, like 1 or 1;3");
                }
            }
        }
        List<QuestionRules.Option> options = new ArrayList<>();
        if (type == QuestionType.TRUE_FALSE && texts.isEmpty()) {
            if (trueFalseAnswer == null) err.putIfAbsent(CORRECT, "Write true or false");
            else {
                options.add(new QuestionRules.Option("True", trueFalseAnswer));
                options.add(new QuestionRules.Option("False", !trueFalseAnswer));
            }
        } else {
            for (int i = 0; i < texts.size(); i++) {
                boolean correct = correctColumns.contains(columnNo.get(i))
                        || (trueFalseAnswer != null && texts.get(i).equalsIgnoreCase(trueFalseAnswer ? "true" : "false"));
                options.add(new QuestionRules.Option(texts.get(i), correct));
            }
        }

        List<QuestionRules.Answer> answers = new ArrayList<>();
        for (String a : splitEscaped(undoNeutralising(row.get(ACCEPTED)))) answers.add(new QuestionRules.Answer(a, false));

        BigDecimal marks = number(row.get(MARKS), MARKS, err);
        BigDecimal negative = number(row.get(NEGATIVE), NEGATIVE, err);
        Long categoryId = null;
        String categoryCell = row.get(CATEGORY).trim();
        if (!categoryCell.isEmpty()) {
            categoryId = categoryIdOf.apply(categoryCell);
            if (categoryId == null) err.put(CATEGORY, "Unknown category \"" + categoryCell + "\"");
        }
        String explanation = undoNeutralising(row.get(EXPLANATION));

        if (type == null || !err.isEmpty()) {
            // Still report the rule problems of the cells that did parse, so one upload shows everything at once.
            if (type != null) {
                QuestionRules.Result r = QuestionRules.check(new QuestionRules.Draft(type, undoNeutralising(row.get(QUESTION)), marks, negative,
                        explanation, null, categoryId, options, answers));
                r.errors().forEach((k, v) -> err.putIfAbsent(columnFor(k), v));
            } else if (undoNeutralising(row.get(QUESTION)).isEmpty()) {
                err.put(QUESTION, "Write the question");
            }
            return new Parsed(null, err);
        }
        QuestionRules.Result r = QuestionRules.check(new QuestionRules.Draft(type, undoNeutralising(row.get(QUESTION)), marks, negative,
                explanation, null, categoryId, options, answers));
        if (!r.ok()) {
            r.errors().forEach((k, v) -> err.putIfAbsent(columnFor(k), v));
            return new Parsed(null, err);
        }
        return new Parsed(r.clean(), err);
    }

    /** The CSV column a rule problem belongs to. */
    static String columnFor(String field) {
        if (field.equals("content")) return QUESTION;
        if (field.equals("type")) return TYPE;
        if (field.equals("marks")) return MARKS;
        if (field.equals("negativeMarks")) return NEGATIVE;
        if (field.equals("explanation")) return EXPLANATION;
        if (field.equals("categoryId")) return CATEGORY;
        if (field.startsWith("acceptedAnswers")) return ACCEPTED;
        if (field.startsWith("options[")) {
            int i = Integer.parseInt(field.substring(8, field.indexOf(']')));
            return OPTION_COLUMNS[Math.min(i, OPTION_COLUMNS.length - 1)];
        }
        if (field.equals("options")) return CORRECT;
        return QUESTION;
    }

    private static QuestionType typeOf(String cell) {
        String t = cell == null ? "" : cell.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s\\-]+", "_");
        return switch (t) {
            case "SINGLE_CHOICE", "SINGLE", "MCQ", "SINGLE_CORRECT" -> QuestionType.SINGLE_CHOICE;
            case "MULTIPLE_CHOICE", "MULTIPLE", "MULTI", "MULTIPLE_CORRECT" -> QuestionType.MULTIPLE_CHOICE;
            case "TRUE_FALSE", "TRUEFALSE", "TF", "BOOLEAN" -> QuestionType.TRUE_FALSE;
            case "SHORT_ANSWER", "SHORT", "TEXT" -> QuestionType.SHORT_ANSWER;
            case "DESCRIPTIVE", "ESSAY", "LONG_ANSWER" -> QuestionType.DESCRIPTIVE;
            default -> null;
        };
    }

    private static BigDecimal number(String cell, String column, Map<String, String> err) {
        if (cell == null || cell.isBlank()) return null;
        try {
            return new BigDecimal(cell.trim());
        } catch (NumberFormatException e) {
            err.put(column, "Write a number like 5 or 2.5");
            return null;
        }
    }

    /** Removes the one apostrophe our export puts before a cell that starts with = + - @ (so export then import is lossless). */
    static String undoNeutralising(String cell) {
        if (cell == null) return "";
        if (cell.length() > 1 && cell.charAt(0) == '\'') {
            char c = cell.charAt(1);
            if (c == '=' || c == '+' || c == '-' || c == '@') return cell.substring(1);
        }
        return cell;
    }

    /** Splits on | except "\|"; "\\" is one backslash. */
    static List<String> splitEscaped(String cell) {
        List<String> out = new ArrayList<>();
        if (cell == null || cell.isBlank()) return out;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < cell.length(); i++) {
            char c = cell.charAt(i);
            if (c == '\\' && i + 1 < cell.length() && (cell.charAt(i + 1) == '|' || cell.charAt(i + 1) == '\\')) {
                cur.append(cell.charAt(++i));
            } else if (c == '|') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    // ---------------------------------------------------------------- export

    public static List<String> header() {
        return ALL;
    }

    /** One bank question as a CSV line (cells are neutralised by CsvWriter when written). categoryLabel: title of its category or "". */
    public static List<String> row(Question q, String categoryLabel) {
        Map<String, String> cells = new LinkedHashMap<>();
        for (String c : ALL) cells.put(c, "");
        cells.put(TYPE, q.getType().name());
        cells.put(QUESTION, q.getContent());
        List<QuestionOption> options = q.getOptions().stream().sorted(java.util.Comparator.comparingInt(QuestionOption::getPosition)).toList();
        StringBuilder correct = new StringBuilder();
        for (int i = 0; i < options.size() && i < OPTION_COLUMNS.length; i++) {
            cells.put(OPTION_COLUMNS[i], options.get(i).getText());
            if (options.get(i).isCorrect() && q.getType() != QuestionType.TRUE_FALSE) {
                if (correct.length() > 0) correct.append(';');
                correct.append(i + 1);
            }
        }
        if (q.getType() == QuestionType.TRUE_FALSE) {
            cells.put(CORRECT, options.stream().anyMatch(o -> o.isCorrect() && o.getText().equalsIgnoreCase("true")) ? "true" : "false");
        } else {
            cells.put(CORRECT, correct.toString());
        }
        cells.put(ACCEPTED, q.getAcceptedAnswers().stream().map(QuestionAcceptedAnswer::getAnswer)
                .map(a -> a.replace("\\", "\\\\").replace("|", "\\|")).collect(java.util.stream.Collectors.joining("|")));
        cells.put(MARKS, q.getMarks().stripTrailingZeros().toPlainString());
        cells.put(NEGATIVE, q.getNegativeMarks().stripTrailingZeros().toPlainString());
        cells.put(EXPLANATION, q.getExplanation() == null ? "" : q.getExplanation());
        cells.put(CATEGORY, categoryLabel == null ? "" : categoryLabel);
        return new ArrayList<>(cells.values());
    }
}
