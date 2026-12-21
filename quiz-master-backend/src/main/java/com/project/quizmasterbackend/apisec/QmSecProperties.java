package com.project.quizmasterbackend.apisec;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Server configuration of the API security layer (spec 12.1), property prefix {@code security.api}. Everything defaults to "off": with
 * {@code enabled=false} nothing else is read, no key is loaded and no request is touched.
 *
 * @param enabled           master switch (env SECURITY_API_ENABLED)
 * @param keyDir            folder with the server key files, outside Git (env SECURITY_API_KEY_DIR)
 * @param mode              group 1 and group 2 mode: "enforce" or "report-only" (env SECURITY_API_MODE_GROUP1, SECURITY_API_MODE_GROUP2)
 * @param reportOnlyUntil   YYYY-MM-DD, required while enabled and a group is report-only, at most 30 days after the start-up date (env SECURITY_API_REPORT_ONLY_UNTIL)
 * @param autosaveSignOnly  exam autosave routes become sign-only (the Q4 fallback)
 * @param clockSkewSeconds  accepted difference between the client's corrected time and the server time (default 120)
 * @param keyCacheTtlSeconds longest time a device key may be cached; 30 at most (a revoked key stops working within this time)
 * @param maxBodyBytes      JSON request body limit (default 1 MiB)
 * @param maxMultipartBytes multipart request body limit (default 22 MiB + 16)
 * @param minVersion        oldest accepted protocol version
 * @param allowTestKeys     only for automated tests: accept the published TEST ONLY keys of the protocol spec. Never set it anywhere else
 */
@ConfigurationProperties(prefix = "security.api")
public record QmSecProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("") String keyDir,
        @DefaultValue Mode mode,
        @DefaultValue("") String reportOnlyUntil,
        @DefaultValue("false") boolean autosaveSignOnly,
        @DefaultValue("120") int clockSkewSeconds,
        @DefaultValue("30") int keyCacheTtlSeconds,
        @DefaultValue("1048576") long maxBodyBytes,
        @DefaultValue("23068688") long maxMultipartBytes,
        @DefaultValue("qm-sec/1") String minVersion,
        @DefaultValue("false") boolean allowTestKeys) {

    /** Group 1 (encrypt and sign) defaults to enforce, group 2 (sign only) to report-only (decision Q5 C). */
    public record Mode(@DefaultValue("enforce") String group1, @DefaultValue("report-only") String group2) {
    }

    public static final String ENFORCE = "enforce";
    public static final String REPORT_ONLY = "report-only";
    public static final int MAX_REPORT_ONLY_DAYS = 30;

    /** All defaults, switch off. */
    public static QmSecProperties defaults() {
        return new QmSecProperties(false, "", new Mode(ENFORCE, REPORT_ONLY), "", false, 120, 30, 1048576, 22L * 1024 * 1024 + 16, QmSec.VERSION, false);
    }

    public QmSecProperties withEnabled(boolean value) {
        return new QmSecProperties(value, keyDir, mode, reportOnlyUntil, autosaveSignOnly, clockSkewSeconds, keyCacheTtlSeconds, maxBodyBytes, maxMultipartBytes, minVersion, allowTestKeys);
    }

    public QmSecProperties withModes(String group1, String group2) {
        return new QmSecProperties(enabled, keyDir, new Mode(group1, group2), reportOnlyUntil, autosaveSignOnly, clockSkewSeconds, keyCacheTtlSeconds, maxBodyBytes, maxMultipartBytes, minVersion, allowTestKeys);
    }

    public QmSecProperties withReportOnlyUntil(String value) {
        return new QmSecProperties(enabled, keyDir, mode, value, autosaveSignOnly, clockSkewSeconds, keyCacheTtlSeconds, maxBodyBytes, maxMultipartBytes, minVersion, allowTestKeys);
    }

    public QmSecProperties withKeyCacheTtlSeconds(int value) {
        return new QmSecProperties(enabled, keyDir, mode, reportOnlyUntil, autosaveSignOnly, clockSkewSeconds, value, maxBodyBytes, maxMultipartBytes, minVersion, allowTestKeys);
    }

    public QmSecProperties withClockSkewSeconds(int value) {
        return new QmSecProperties(enabled, keyDir, mode, reportOnlyUntil, autosaveSignOnly, value, keyCacheTtlSeconds, maxBodyBytes, maxMultipartBytes, minVersion, allowTestKeys);
    }

    public QmSecProperties withAutosaveSignOnly(boolean value) {
        return new QmSecProperties(enabled, keyDir, mode, reportOnlyUntil, value, clockSkewSeconds, keyCacheTtlSeconds, maxBodyBytes, maxMultipartBytes, minVersion, allowTestKeys);
    }

    /** The end date of report-only, or null when none is set. Throws IllegalArgumentException for a bad format. */
    public LocalDate reportOnlyUntilDate() {
        if (reportOnlyUntil == null || reportOnlyUntil.isBlank()) return null;
        try {
            return LocalDate.parse(reportOnlyUntil.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("security.api.report-only-until must be a date as YYYY-MM-DD");
        }
    }

    /** Whether a group is configured report-only. */
    public boolean group1ReportOnly() {
        return REPORT_ONLY.equals(mode.group1());
    }

    public boolean group2ReportOnly() {
        return REPORT_ONLY.equals(mode.group2());
    }

    /**
     * Start-up validation (only meaningful when enabled): returns every problem so the operator can fix them in one go. An empty list is valid.
     *
     * @param today the start-up date (UTC)
     */
    public List<String> problems(LocalDate today) {
        List<String> p = new ArrayList<>();
        if (!ENFORCE.equals(mode.group1()) && !REPORT_ONLY.equals(mode.group1())) p.add("security.api.mode.group1 must be enforce or report-only");
        if (!ENFORCE.equals(mode.group2()) && !REPORT_ONLY.equals(mode.group2())) p.add("security.api.mode.group2 must be enforce or report-only");
        if (keyCacheTtlSeconds < 1 || keyCacheTtlSeconds > 30) p.add("security.api.key-cache-ttl-seconds must be between 1 and 30 (a revoked device key must stop working within 30 seconds)");
        if (clockSkewSeconds < 1 || clockSkewSeconds > 300) p.add("security.api.clock-skew-seconds must be between 1 and 300");
        if (maxBodyBytes < 1024) p.add("security.api.max-body-bytes must be at least 1024");
        if (maxMultipartBytes < maxBodyBytes) p.add("security.api.max-multipart-bytes must not be smaller than max-body-bytes");
        if (!QmSec.VERSION.equals(minVersion)) p.add("security.api.min-version must be " + QmSec.VERSION + " (the only version that exists)");
        LocalDate until = null;
        try {
            until = reportOnlyUntilDate();
        } catch (IllegalArgumentException e) {
            p.add(e.getMessage());
        }
        boolean anyReportOnly = group1ReportOnly() || group2ReportOnly();
        if (anyReportOnly && until == null && (reportOnlyUntil == null || reportOnlyUntil.isBlank())) {
            p.add("security.api.report-only-until (SECURITY_API_REPORT_ONLY_UNTIL, YYYY-MM-DD) is required while a group is report-only: report-only must have an end date");
        }
        if (until != null && until.isAfter(today.plusDays(MAX_REPORT_ONLY_DAYS))) {
            p.add("security.api.report-only-until is more than " + MAX_REPORT_ONLY_DAYS + " days after the start-up date; choose a date within " + MAX_REPORT_ONLY_DAYS + " days");
        }
        return p;
    }

    /** Throws IllegalStateException listing all problems; does nothing when the switch is off or the settings are valid. */
    public void validate(LocalDate today) {
        if (!enabled) return;
        List<String> p = problems(today);
        if (!p.isEmpty()) throw new IllegalStateException("Phase 16 security (qm-sec/1) configuration is invalid: " + String.join("; ", p));
    }
}
