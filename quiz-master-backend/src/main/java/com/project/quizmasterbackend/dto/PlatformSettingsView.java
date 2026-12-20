package com.project.quizmasterbackend.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Every platform setting on one screen. GET returns all of them; PUT accepts any subset (a field left out stays as it is).
 * Sender: the name and address emails come from (blank = use the configured sender). examReminderOffsets are ISO-8601 durations
 * ("PT24H"). commissionDefaultPercent is the platform's cut of a paid quiz in percent (0-100, two decimals).
 *
 * <p>Phase 16.2, API security layer (docs/security/16.1-PROTOCOL-SPEC.md 9.5 and 12.3). They have no effect while the server switch
 * security.api.enabled is off. securityModeGroup1/2: "config" (follow the server), "report-only" or "enforce"; a value weaker than the server
 * configuration is refused with 422 SEC_SETTING_WEAKER. securityAutosaveSignOnly: "config" or "false". securityDeviceLimit 1-20 (default 10),
 * securityClientKeyLifetimeDays 7-90 (default 90), securityRetiringGraceHours 1-24 (default 24). The last three fields are read-only information:
 * whether the server switch is on and the effective modes (the stricter of server configuration and these settings).
 */
public record PlatformSettingsView(String senderName, String senderAddress, BigDecimal commissionDefaultPercent,
                                   Boolean requireVerifiedEmailToAttempt, List<String> examReminderOffsets, Boolean contactFormEnabled,
                                   Boolean requireReviewForPublic, Boolean requireLoginForNoteDownload, Integer learningNoteMaxMb,
                                   Integer collegeMediaQuotaMb, Boolean homeLearningRowsVisible,
                                   String securityModeGroup1, String securityModeGroup2, String securityAutosaveSignOnly,
                                   Integer securityDeviceLimit, Integer securityClientKeyLifetimeDays, Integer securityRetiringGraceHours,
                                   Boolean securityApiEnabled, String securityEffectiveModeGroup1, String securityEffectiveModeGroup2) {
}
