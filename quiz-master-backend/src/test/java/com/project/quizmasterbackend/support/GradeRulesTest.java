package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.GradeBand;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GradeRulesTest {

    static GradeBand b(String g, String min) {
        return new GradeBand(g, min == null ? null : new BigDecimal(min));
    }

    static BigDecimal max(String v) {
        return new BigDecimal(v);
    }

    @Test
    void defaultScaleGivesTheAgreedGrades() {
        var bands = GradeRules.DEFAULT_BANDS;
        assertThat(GradeRules.gradeOf(bands, max("100"), max("10"))).isEqualTo("A+");
        assertThat(GradeRules.gradeOf(bands, max("90.00"), max("10"))).isEqualTo("A+");
        assertThat(GradeRules.gradeOf(bands, max("89.99"), max("10"))).isEqualTo("A");
        assertThat(GradeRules.gradeOf(bands, max("80"), max("10"))).isEqualTo("A");
        assertThat(GradeRules.gradeOf(bands, max("75"), max("10"))).isEqualTo("B");
        assertThat(GradeRules.gradeOf(bands, max("60"), max("10"))).isEqualTo("C");
        assertThat(GradeRules.gradeOf(bands, max("50"), max("10"))).isEqualTo("D");
        assertThat(GradeRules.gradeOf(bands, max("49.99"), max("10"))).isEqualTo("F");
        assertThat(GradeRules.gradeOf(bands, max("0"), max("10"))).isEqualTo("F");
    }

    @Test
    void aQuizWithoutMarksHasNoGrade() {
        assertThat(GradeRules.gradeOf(GradeRules.DEFAULT_BANDS, BigDecimal.ZERO, BigDecimal.ZERO)).isNull();
        assertThat(GradeRules.gradeOf(GradeRules.DEFAULT_BANDS, BigDecimal.ZERO, null)).isNull();
    }

    @Test
    void percentageIsRoundedToTwoDecimalsAndClamped() {
        assertThat(GradeRules.percentage(max("1"), max("3"))).isEqualByComparingTo("33.33");
        assertThat(GradeRules.percentage(max("2"), max("3"))).isEqualByComparingTo("66.67");
        assertThat(GradeRules.percentage(max("12"), max("10"))).isEqualByComparingTo("100");
        assertThat(GradeRules.percentage(max("-1"), max("10"))).isEqualByComparingTo("0");
        assertThat(GradeRules.percentage(max("5"), BigDecimal.ZERO)).isEqualByComparingTo("0");
        assertThat(GradeRules.percentage(null, max("10"))).isEqualByComparingTo("0");
    }

    @Test
    void aValidScaleIsAcceptedAndCleaned() {
        var clean = GradeRules.require(List.of(b(" Gold ", "75"), b("Silv", "40.5"), b("None", "0")));
        assertThat(clean).extracting(GradeBand::grade).containsExactly("Gold", "Silv", "None");
        assertThat(clean.get(1).minPercent()).isEqualByComparingTo("40.5");
        assertThat(GradeRules.require(List.of(b("Pass", "0")))).hasSize(1);
    }

    @Test
    void invalidScalesListEveryProblem() {
        assertThatThrownBy(() -> GradeRules.require(null)).isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> GradeRules.require(List.of())).isInstanceOf(FieldValidationException.class);
        List<GradeBand> many = new ArrayList<>();
        for (int i = 12; i >= 0; i--) many.add(b("G" + i, String.valueOf(i)));
        assertThatThrownBy(() -> GradeRules.require(many)).isInstanceOf(FieldValidationException.class);

        assertThat(fields(b("A", "90"), b("A", "50"), b("B", "0"))).containsKey("bands[1].grade");           // duplicate
        assertThat(fields(b("a", "90"), b("A", "0"))).containsKey("bands[1].grade");                         // duplicate ignoring case
        assertThat(fields(b("TOOLONG", "90"), b("B", "0"))).containsKey("bands[0].grade");                   // over 5 characters
        assertThat(fields(b(" ", "90"), b("B", "0"))).containsKey("bands[0].grade");                         // blank
        assertThat(fields(b("A", "50"), b("B", "60"), b("C", "0"))).containsKey("bands[1].minPercent");      // not descending
        assertThat(fields(b("A", "50"), b("B", "50"), b("C", "0"))).containsKey("bands[1].minPercent");      // not strictly
        assertThat(fields(b("A", "90"), b("B", "10"))).containsKey("bands[1].minPercent");                   // last band not 0
        assertThat(fields(b("A", "101"), b("B", "0"))).containsKey("bands[0].minPercent");                   // above 100
        assertThat(fields(b("A", "-1"), b("B", "0"))).containsKey("bands[0].minPercent");                    // below 0
        assertThat(fields(b("A", "90.123"), b("B", "0"))).containsKey("bands[0].minPercent");                // 3 decimals
        assertThat(fields(b("A", null), b("B", "0"))).containsKey("bands[0].minPercent");                    // missing
    }

    static java.util.Map<String, String> fields(GradeBand... bands) {
        try {
            GradeRules.require(List.of(bands));
            throw new AssertionError("expected a validation failure");
        } catch (FieldValidationException e) {
            return e.getFields();
        }
    }
}
