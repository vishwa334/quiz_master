package com.project.quizmasterbackend.dto;

import java.util.List;

/**
 * The platform's notification settings. examReminderOffsets are ISO-8601 durations before the exam opens, longest first
 * (for example ["PT24H","PT1H"]); an empty list switches reminders off.
 */
public record NotificationSettingsView(boolean requireVerifiedEmailToAttempt, List<String> examReminderOffsets, boolean contactFormEnabled) {
}
