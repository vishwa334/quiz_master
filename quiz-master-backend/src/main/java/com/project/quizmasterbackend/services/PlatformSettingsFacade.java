package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.apisec.SecuritySettings;
import com.project.quizmasterbackend.dto.NotificationSettingsView;
import com.project.quizmasterbackend.dto.PlatformSettingsView;
import com.project.quizmasterbackend.email.MailIdentity;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.learning.LearningSettings;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.payments.CommissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The platform settings screen: one view over the settings that already live in their own stores (email sender, commission default, notification
 * settings, learning settings, home rows). Nothing is stored twice; each save goes to the store that owns the setting, which validates it
 * and writes its own audit row, and this class adds one audit row naming what changed. A group that did not change is not written.
 */
@Service
public class PlatformSettingsFacade {

    private final MailIdentity identity;
    private final CommissionService commission;
    private final PlatformSettings notifications;
    private final LearningSettings learning;
    private final AuditService audit;
    private final SecuritySettings security;

    public PlatformSettingsFacade(MailIdentity identity, CommissionService commission, PlatformSettings notifications,
                                  LearningSettings learning, AuditService audit, SecuritySettings security) {
        this.identity = identity;
        this.commission = commission;
        this.notifications = notifications;
        this.learning = learning;
        this.audit = audit;
        this.security = security;
    }

    @Transactional(readOnly = true)
    public PlatformSettingsView view() {
        NotificationSettingsView n = notifications.view();
        LearningSettings.View l = learning.view();
        SecuritySettings.View s = security.view();
        SecuritySettings.Effective e = security.effective();
        return new PlatformSettingsView(identity.fromName(), identity.fromAddress(), commission.defaultRate(),
                n.requireVerifiedEmailToAttempt(), n.examReminderOffsets(), n.contactFormEnabled(),
                l.requireReviewForPublic(), l.requireLoginForNoteDownload(), l.learningNoteMaxMb(), l.collegeMediaQuotaMb(),
                learning.homeRowsVisible(),
                s.modeGroup1(), s.modeGroup2(), s.autosaveSignOnly(), s.deviceLimit(), s.clientKeyLifetimeDays(), s.retiringGraceHours(),
                security.enabled(), e.modeGroup1(), e.modeGroup2());
    }

    @Transactional
    public PlatformSettingsView update(PlatformSettingsView r, long actorUserId) {
        if (r == null) throw new FieldValidationException("settings", "Settings are required");
        PlatformSettingsView now = view();
        List<String> changed = new ArrayList<>();

        // Phase 16.2: the security settings go first, so a refused weaker value (422 SEC_SETTING_WEAKER) stops the whole save before anything is written.
        // Each changed value gets its own security audit row (TC-28); the refusal itself is audited even though this transaction rolls back.
        SecuritySettings.Update securityRequest = new SecuritySettings.Update(r.securityModeGroup1(), r.securityModeGroup2(), r.securityAutosaveSignOnly(),
                r.securityDeviceLimit(), r.securityClientKeyLifetimeDays(), r.securityRetiringGraceHours());
        if (!securityRequest.isEmpty()) {
            SecuritySettings.View before = security.view();
            if (!before.equals(security.update(securityRequest, actorUserId))) changed.add("security");
        }

        if ((r.senderName() != null && !r.senderName().trim().equals(now.senderName()))
                || (r.senderAddress() != null && !r.senderAddress().trim().equals(now.senderAddress()))) {
            identity.save(r.senderName() == null ? now.senderName() : r.senderName(), r.senderAddress() == null ? now.senderAddress() : r.senderAddress(), actorUserId);
            changed.add("sender");
        }
        if (r.commissionDefaultPercent() != null && r.commissionDefaultPercent().compareTo(now.commissionDefaultPercent()) != 0) {
            commission.setDefault(r.commissionDefaultPercent(), actorUserId);
            changed.add("commissionDefaultPercent");
        }
        boolean verified = pick(r.requireVerifiedEmailToAttempt(), now.requireVerifiedEmailToAttempt());
        boolean contact = pick(r.contactFormEnabled(), now.contactFormEnabled());
        List<String> offsets = r.examReminderOffsets() == null ? now.examReminderOffsets() : r.examReminderOffsets();
        boolean offsetsChanged = r.examReminderOffsets() != null && !sameOffsets(r.examReminderOffsets(), now.examReminderOffsets());
        if (verified != now.requireVerifiedEmailToAttempt() || contact != now.contactFormEnabled() || offsetsChanged) {
            notifications.update(new NotificationSettingsView(verified, offsets, contact), actorUserId);
            changed.add("notifications");
        }
        LearningSettings.View lNow = learning.view();
        LearningSettings.View lNext = new LearningSettings.View(pick(r.requireReviewForPublic(), lNow.requireReviewForPublic()),
                pick(r.requireLoginForNoteDownload(), lNow.requireLoginForNoteDownload()),
                r.learningNoteMaxMb() == null ? lNow.learningNoteMaxMb() : r.learningNoteMaxMb(),
                r.collegeMediaQuotaMb() == null ? lNow.collegeMediaQuotaMb() : r.collegeMediaQuotaMb());
        if (!lNext.equals(lNow)) {
            learning.update(lNext, actorUserId);
            changed.add("learning");
        }
        if (r.homeLearningRowsVisible() != null && !Objects.equals(r.homeLearningRowsVisible(), now.homeLearningRowsVisible())) {
            learning.setHomeRowsVisible(r.homeLearningRowsVisible(), actorUserId);
            changed.add("homeLearningRowsVisible");
        }
        if (!changed.isEmpty()) {
            audit.record(actorUserId, null, AuditAction.PLATFORM_SETTINGS_UPDATED, "SETTINGS", null, "changed: " + String.join(", ", changed));
        }
        return view();
    }

    private static boolean pick(Boolean requested, boolean current) {
        return requested == null ? current : requested;
    }

    private static boolean sameOffsets(List<String> a, List<String> b) {
        return new java.util.HashSet<>(a.stream().map(String::trim).toList()).equals(new java.util.HashSet<>(b));
    }
}
