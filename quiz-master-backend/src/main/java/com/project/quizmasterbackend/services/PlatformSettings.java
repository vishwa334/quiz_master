package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.NotificationSettingsView;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.PlatformSetting;
import com.project.quizmasterbackend.repository.PlatformSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The platform settings of the email phase, stored in platform_setting. Every setting defaults to the behaviour that existed before
 * the setting did: nobody is blocked for an unverified email, reminders at 24 hours and 1 hour, contact form on.
 */
@Service
public class PlatformSettings {

    public static final String REQUIRE_VERIFIED = "requireVerifiedEmailToAttempt";
    public static final String REMINDER_OFFSETS = "examReminderOffsets";
    public static final String CONTACT_ENABLED = "contactFormEnabled";

    public static final String DEFAULT_OFFSETS = "PT24H,PT1H";
    static final int MAX_OFFSETS = 5;
    static final Duration MAX_OFFSET = Duration.ofDays(14);

    private final PlatformSettingRepository settings;
    private final AuditService audit;

    public PlatformSettings(PlatformSettingRepository settings, AuditService audit) {
        this.settings = settings;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public boolean requireVerifiedEmailToAttempt() {
        return bool(REQUIRE_VERIFIED, false);
    }

    @Transactional(readOnly = true)
    public boolean contactFormEnabled() {
        return bool(CONTACT_ENABLED, true);
    }

    /** The reminder offsets, shortest first (the order the reminder job wants). */
    @Transactional(readOnly = true)
    public List<Duration> examReminderOffsets() {
        List<Duration> out = new ArrayList<>(parseOffsets(string(REMINDER_OFFSETS, DEFAULT_OFFSETS)));
        out.sort(Comparator.naturalOrder());
        return out;
    }

    @Transactional(readOnly = true)
    public NotificationSettingsView view() {
        List<String> offsets = examReminderOffsets().stream().sorted(Comparator.reverseOrder()).map(Duration::toString).toList();
        return new NotificationSettingsView(requireVerifiedEmailToAttempt(), offsets, contactFormEnabled());
    }

    /** Saves the three settings together (the screen sends them all), with one audit row. */
    @Transactional
    public NotificationSettingsView update(NotificationSettingsView request, long actorUserId) {
        if (request == null) throw new FieldValidationException("examReminderOffsets", "Settings are required");
        List<Duration> offsets = validateOffsets(request.examReminderOffsets());
        set(REQUIRE_VERIFIED, Boolean.toString(request.requireVerifiedEmailToAttempt()), actorUserId);
        set(REMINDER_OFFSETS, offsets.stream().sorted(Comparator.reverseOrder()).map(Duration::toString).collect(Collectors.joining(",")), actorUserId);
        set(CONTACT_ENABLED, Boolean.toString(request.contactFormEnabled()), actorUserId);
        NotificationSettingsView now = view();
        audit.record(actorUserId, null, AuditAction.NOTIFICATION_SETTINGS_UPDATED, "SETTINGS", null,
                "requireVerifiedEmailToAttempt=" + now.requireVerifiedEmailToAttempt() + ", examReminderOffsets=" + String.join("|", now.examReminderOffsets())
                        + ", contactFormEnabled=" + now.contactFormEnabled());
        return now;
    }

    /** Each entry must be an ISO-8601 duration between 1 minute and 14 days; at most 5, no repeats. Returned as durations. */
    static List<Duration> validateOffsets(List<String> raw) {
        if (raw == null) throw new FieldValidationException("examReminderOffsets", "Give a list of durations such as PT24H and PT1H (it can be empty)");
        if (raw.size() > MAX_OFFSETS) throw new FieldValidationException("examReminderOffsets", "At most " + MAX_OFFSETS + " reminders");
        List<Duration> out = new ArrayList<>();
        for (String s : raw) {
            Duration d = parse(s);
            if (d == null || d.compareTo(Duration.ofMinutes(1)) < 0 || d.compareTo(MAX_OFFSET) > 0) {
                throw new FieldValidationException("examReminderOffsets", "\"" + s + "\" is not a duration between 1 minute and 14 days (use the form PT24H or PT30M)");
            }
            if (out.contains(d)) throw new FieldValidationException("examReminderOffsets", "Each reminder time can be used once");
            out.add(d);
        }
        return out;
    }

    private static List<Duration> parseOffsets(String csv) {
        List<Duration> out = new ArrayList<>();
        if (csv == null || csv.isBlank()) return out;
        for (String s : csv.split(",")) {
            Duration d = parse(s);
            if (d != null && !d.isNegative() && !d.isZero() && !out.contains(d)) out.add(d);
        }
        return out;
    }

    private static Duration parse(String s) {
        if (s == null) return null;
        try {
            return Duration.parse(s.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private boolean bool(String key, boolean fallback) {
        return settings.findById(key).map(s -> Boolean.parseBoolean(s.getValue().trim())).orElse(fallback);
    }

    private String string(String key, String fallback) {
        return settings.findById(key).map(PlatformSetting::getValue).orElse(fallback);
    }

    private void set(String key, String value, long actorUserId) {
        PlatformSetting row = settings.findById(key).orElseGet(() -> {
            PlatformSetting s = new PlatformSetting();
            s.setKey(key);
            return s;
        });
        row.setValue(value);
        row.setUpdatedBy(actorUserId);
        row.setUpdatedAt(java.time.Instant.now());
        settings.save(row);
    }
}
