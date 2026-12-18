package com.project.quizmasterbackend.imports;

import com.project.quizmasterbackend.imports.CsvImportParser.RawRow;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionAcceptedAnswer;
import com.project.quizmasterbackend.models.QuestionOption;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.support.QuestionRules;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class QuestionCsvTest {

    static RawRow row(String... kv) {
        Map<String, String> cells = new LinkedHashMap<>();
        for (String c : QuestionCsv.ALL) cells.put(c, "");
        for (int i = 0; i < kv.length; i += 2) cells.put(kv[i], kv[i + 1]);
        return new RawRow(2, cells, false);
    }

    static Question question(QuestionType type, String content, String[] options, int[] correct, String... answers) {
        Question q = new Question();
        q.setType(type);
        q.setContent(content);
        q.setMarks(new BigDecimal("2.50"));
        q.setNegativeMarks(BigDecimal.ZERO);
        for (int i = 0; i < options.length; i++) {
            QuestionOption o = new QuestionOption();
            o.setPosition(i + 1);
            o.setText(options[i]);
            for (int c : correct) if (c == i + 1) o.setCorrect(true);
            q.getOptions().add(o);
        }
        for (String a : answers) {
            QuestionAcceptedAnswer qa = new QuestionAcceptedAnswer();
            qa.setAnswer(a);
            q.getAcceptedAnswers().add(qa);
        }
        return q;
    }

    /** What a spreadsheet reader hands the import after a person saves the exported file: the exact cells, neutralised by the writer. */
    static RawRow viaFile(List<String> line) {
        List<String> header = QuestionCsv.header();
        StringBuilder csv = new StringBuilder(String.join(",", header)).append("\r\n");
        for (int i = 0; i < line.size(); i++) csv.append(i > 0 ? "," : "").append(CsvWriter.cell(line.get(i)));
        csv.append("\r\n");
        List<RawRow> rows = CsvImportParser.parse(csv.toString().getBytes(StandardCharsets.UTF_8), QuestionCsv.SPEC);
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    @Test
    void exportThenImportKeepsEveryTypeAndNeutralisesFormulas() {
        Question single = question(QuestionType.SINGLE_CHOICE, "=HYPERLINK(\"http://evil\")", new String[]{"@SUM(1)", "-1+1", "a, b"}, new int[]{2});
        List<String> exported = QuestionCsv.row(single, "");
        assertThat(CsvWriter.cell(exported.get(1))).startsWith("\"'=").doesNotStartWith("=");
        QuestionCsv.Parsed p = QuestionCsv.parse(viaFile(exported), s -> null);
        assertThat(p.ok()).as(p.errors().toString()).isTrue();
        assertThat(p.draft().content()).isEqualTo(single.getContent()); // the apostrophe is not stored
        assertThat(p.draft().options()).extracting(QuestionRules.Option::text).containsExactly("@SUM(1)", "-1+1", "a, b");
        assertThat(p.draft().options()).extracting(QuestionRules.Option::correct).containsExactly(false, true, false);
        assertThat(p.draft().marks()).isEqualByComparingTo("2.5");

        Question multi = question(QuestionType.MULTIPLE_CHOICE, "Multi", new String[]{"A", "B", "C"}, new int[]{1, 3});
        assertThat(QuestionCsv.parse(viaFile(QuestionCsv.row(multi, "")), s -> null).draft().options())
                .extracting(QuestionRules.Option::correct).containsExactly(true, false, true);

        Question tf = question(QuestionType.TRUE_FALSE, "TF", new String[]{"True", "False"}, new int[]{2});
        QuestionCsv.Parsed tfp = QuestionCsv.parse(viaFile(QuestionCsv.row(tf, "")), s -> null);
        assertThat(tfp.draft().options()).extracting(QuestionRules.Option::correct).containsExactly(false, true);

        Question sa = question(QuestionType.SHORT_ANSWER, "Capital?", new String[]{}, new int[]{}, "Paris", "a|b", "back\\slash");
        QuestionCsv.Parsed sap = QuestionCsv.parse(viaFile(QuestionCsv.row(sa, "")), s -> null);
        assertThat(sap.ok()).as(sap.errors().toString()).isTrue();
        assertThat(sap.draft().acceptedAnswers()).extracting(QuestionRules.Answer::answer).containsExactly("Paris", "a|b", "back\\slash");

        Question d = question(QuestionType.DESCRIPTIVE, "Explain\nwell", new String[]{}, new int[]{});
        assertThat(QuestionCsv.parse(viaFile(QuestionCsv.row(d, "")), s -> null).draft().content()).isEqualTo("Explain\nwell");
    }

    @Test
    void aHostileCellIsDataNotAFormula() {
        QuestionCsv.Parsed p = QuestionCsv.parse(row(QuestionCsv.TYPE, "SINGLE_CHOICE", QuestionCsv.QUESTION, "=cmd|' /C calc'!A0",
                "option_1", "+1", "option_2", "-1", QuestionCsv.CORRECT, "2"), s -> null);
        assertThat(p.ok()).isTrue();
        assertThat(p.draft().content()).isEqualTo("=cmd|' /C calc'!A0");
        // and when exported again the cell is neutralised
        Question q = question(QuestionType.SINGLE_CHOICE, p.draft().content(), new String[]{"+1", "-1"}, new int[]{2});
        assertThat(CsvWriter.cell(QuestionCsv.row(q, "").get(1))).contains("'=cmd");
        assertThat(CsvWriter.cell(QuestionCsv.row(q, "").get(2))).startsWith("'+1");
    }

    @Test
    void rowErrorsAreReportedPerColumn() {
        assertThat(QuestionCsv.parse(row(QuestionCsv.TYPE, "NOPE", QuestionCsv.QUESTION, "Q"), s -> null).errors()).containsKey(QuestionCsv.TYPE);
        assertThat(QuestionCsv.parse(row(QuestionCsv.TYPE, "SINGLE_CHOICE", QuestionCsv.QUESTION, "Q", "option_1", "A", "option_2", "B"), s -> null).errors())
                .containsKey(QuestionCsv.CORRECT);
        assertThat(QuestionCsv.parse(row(QuestionCsv.TYPE, "SINGLE_CHOICE", QuestionCsv.QUESTION, "Q", "option_1", "A", "option_2", "B", QuestionCsv.CORRECT, "3"), s -> null).errors())
                .containsKey(QuestionCsv.CORRECT);
        assertThat(QuestionCsv.parse(row(QuestionCsv.TYPE, "DESCRIPTIVE", QuestionCsv.QUESTION, "Q", QuestionCsv.MARKS, "abc"), s -> null).errors())
                .containsKey(QuestionCsv.MARKS);
        assertThat(QuestionCsv.parse(row(QuestionCsv.TYPE, "DESCRIPTIVE", QuestionCsv.QUESTION, "Q", QuestionCsv.CATEGORY, "Nope"), s -> null).errors())
                .containsKey(QuestionCsv.CATEGORY);
        assertThat(QuestionCsv.parse(row(QuestionCsv.TYPE, "DESCRIPTIVE", QuestionCsv.QUESTION, "Q", QuestionCsv.CATEGORY, "Maths"), s -> 7L).draft().categoryId()).isEqualTo(7L);
        assertThat(QuestionCsv.parse(row(QuestionCsv.TYPE, "SHORT_ANSWER", QuestionCsv.QUESTION, "Q"), s -> null).errors()).isNotEmpty();
        // several problems in one row are all listed
        assertThat(QuestionCsv.parse(row(QuestionCsv.TYPE, "DESCRIPTIVE", QuestionCsv.QUESTION, "", QuestionCsv.MARKS, "-3"), s -> null).errors())
                .containsKeys(QuestionCsv.QUESTION, QuestionCsv.MARKS);
    }

    @Test
    void helpersUndoOnlyOurApostropheAndSplitOnUnescapedBars() {
        assertThat(QuestionCsv.undoNeutralising("'=1+1")).isEqualTo("=1+1");
        assertThat(QuestionCsv.undoNeutralising("'+1")).isEqualTo("+1");
        assertThat(QuestionCsv.undoNeutralising("it's")).isEqualTo("it's");
        assertThat(QuestionCsv.undoNeutralising("'quoted'")).isEqualTo("'quoted'");
        assertThat(QuestionCsv.undoNeutralising(null)).isEmpty();
        assertThat(QuestionCsv.splitEscaped("a|b\\|c|\\\\d")).containsExactly("a", "b|c", "\\d");
        assertThat(QuestionCsv.splitEscaped("  ")).isEmpty();
        assertThat(new ArrayList<>(QuestionCsv.header())).startsWith("type", "question", "option_1");
    }
}
