package com.project.quizmasterbackend.apisec;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Server configuration of the layer (spec 12.1): defaults and the start-up checks that apply only while the switch is on. */
class QmSecPropertiesTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Test
    void theDefaultsAreTheSpecDefaultsAndTheSwitchIsOff() {
        QmSecProperties p = QmSecProperties.defaults();
        assertThat(p.enabled()).isFalse();
        assertThat(p.mode().group1()).isEqualTo("enforce");
        assertThat(p.mode().group2()).isEqualTo("report-only");
        assertThat(p.autosaveSignOnly()).isFalse();
        assertThat(p.clockSkewSeconds()).isEqualTo(120);
        assertThat(p.keyCacheTtlSeconds()).isEqualTo(30);
        assertThat(p.maxBodyBytes()).isEqualTo(1024 * 1024);
        assertThat(p.maxMultipartBytes()).isEqualTo(22L * 1024 * 1024 + 16);
        assertThat(p.minVersion()).isEqualTo("qm-sec/1");
        assertThat(p.allowTestKeys()).isFalse();
        assertThat(p.reportOnlyUntilDate()).isNull();
    }

    @Test
    void nothingIsCheckedWhileTheSwitchIsOff() {
        QmSecProperties broken = QmSecProperties.defaults().withKeyCacheTtlSeconds(999).withModes("nonsense", "nonsense").withReportOnlyUntil("garbage");
        broken.validate(TODAY);                                  // no exception: the application starts as today
    }

    @Test
    void reportOnlyNeedsAnEndDateWhileEnabled() {
        QmSecProperties p = QmSecProperties.defaults().withEnabled(true);        // group 2 is report-only by default
        assertThatThrownBy(() -> p.validate(TODAY)).isInstanceOf(IllegalStateException.class).hasMessageContaining("report-only-until").hasMessageContaining("SECURITY_API_REPORT_ONLY_UNTIL");
        p.withReportOnlyUntil("2027-01-15").validate(TODAY);
        p.withModes("enforce", "enforce").validate(TODAY);                        // nothing is report-only: no date needed
    }

    @Test
    void theEndDateIsAtMostThirtyDaysAfterStartup() {
        QmSecProperties p = QmSecProperties.defaults().withEnabled(true);
        p.withReportOnlyUntil("2027-01-19").validate(TODAY);                      // day 30
        assertThatThrownBy(() -> p.withReportOnlyUntil("2027-01-20").validate(TODAY)).hasMessageContaining("30 days");
        p.withReportOnlyUntil("2026-12-01").validate(TODAY);                      // a date in the past is allowed: fail open with alert (owner decision)
        assertThatThrownBy(() -> p.withReportOnlyUntil("15-01-2027").validate(TODAY)).hasMessageContaining("YYYY-MM-DD");
        assertThatThrownBy(() -> p.withReportOnlyUntil("2027-02-30").validate(TODAY)).hasMessageContaining("YYYY-MM-DD");
    }

    @Test
    void theKeyCacheTtlMayNotExceedThirtySeconds() {
        QmSecProperties p = QmSecProperties.defaults().withEnabled(true).withModes("enforce", "enforce");
        p.withKeyCacheTtlSeconds(30).validate(TODAY);
        p.withKeyCacheTtlSeconds(1).validate(TODAY);
        assertThatThrownBy(() -> p.withKeyCacheTtlSeconds(31).validate(TODAY)).hasMessageContaining("key-cache-ttl-seconds");
        assertThatThrownBy(() -> p.withKeyCacheTtlSeconds(0).validate(TODAY)).hasMessageContaining("key-cache-ttl-seconds");
    }

    @Test
    void clockSkewModesAndSizesAreChecked() {
        QmSecProperties p = QmSecProperties.defaults().withEnabled(true).withModes("enforce", "enforce");
        assertThatThrownBy(() -> p.withClockSkewSeconds(0).validate(TODAY)).hasMessageContaining("clock-skew-seconds");
        assertThatThrownBy(() -> p.withClockSkewSeconds(301).validate(TODAY)).hasMessageContaining("clock-skew-seconds");
        assertThatThrownBy(() -> p.withModes("enforced", "enforce").validate(TODAY)).hasMessageContaining("mode.group1");
        assertThatThrownBy(() -> p.withModes("enforce", "Report-Only").validate(TODAY)).hasMessageContaining("mode.group2");
    }

    @Test
    void allProblemsAreReportedAtOnce() {
        QmSecProperties p = QmSecProperties.defaults().withEnabled(true).withKeyCacheTtlSeconds(60);
        assertThat(p.problems(TODAY)).hasSize(2);
    }
}
