package com.project.quizmasterbackend.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Every platform setting on one screen. GET returns all of them; PUT accepts any subset (a field left out stays as it is).
 * Sender: the name and address emails come from (blank = use the configured sender). examReminderOffsets are ISO-8601 durations
 * ("PT24H"). commissionDefaultPercent is the platform's cut of a paid quiz in percent (0-100, two decimals).
 */
public record PlatformSettingsView(String senderName, String senderAddress, BigDecimal commissionDefaultPercent,
                                   Boolean requireVerifiedEmailToAttempt, List<String> examReminderOffsets, Boolean contactFormEnabled,
                                   Boolean requireReviewForPublic, Boolean requireLoginForNoteDownload, Integer learningNoteMaxMb,
                                   Integer collegeMediaQuotaMb, Boolean homeLearningRowsVisible) {
}
