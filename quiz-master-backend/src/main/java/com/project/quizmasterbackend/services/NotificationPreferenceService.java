package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.NotificationPreferenceRequest;
import com.project.quizmasterbackend.dto.NotificationPreferenceView;
import com.project.quizmasterbackend.email.NotificationCategory;
import com.project.quizmasterbackend.email.NotificationPreferences;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The signed-in person's notification settings. The five non-critical emails (quiz assigned, exam time, reminders, exam cancelled,
 * submission receipt) can be switched off; the critical ones are listed as locked and are always sent. Only the caller's own
 * settings are ever read or changed.
 */
@Service
public class NotificationPreferenceService {

    static final String LOCKED_REASON = "Always sent: you need this email to use your account safely.";

    private final NotificationPreferences preferences;
    private final TenantLookup lookup;
    private final AuditService audit;

    public NotificationPreferenceService(NotificationPreferences preferences, TenantLookup lookup, AuditService audit) {
        this.preferences = preferences;
        this.lookup = lookup;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<NotificationPreferenceView> mine() {
        return views(lookup.context().userId());
    }

    /**
     * Applies the given switches (categories not listed stay as they are) and returns the full list. An unknown category is a field
     * error; switching a locked category off is a field error; "on" for a locked one is accepted and changes nothing.
     */
    @Transactional
    public List<NotificationPreferenceView> update(List<NotificationPreferenceRequest> request) {
        long userId = lookup.context().userId();
        Map<String, String> errors = new LinkedHashMap<>();
        Map<NotificationCategory, Boolean> wanted = new LinkedHashMap<>();
        if (request == null) throw new FieldValidationException("items", "Send a list of {category, enabled}");
        for (int i = 0; i < request.size(); i++) {
            NotificationPreferenceRequest r = request.get(i);
            String field = "items[" + i + "]";
            NotificationCategory c = r == null || r.category() == null ? null : parse(r.category());
            if (c == null) {
                errors.put(field + ".category", "is not a known notification");
            } else if (r.enabled() == null) {
                errors.put(field + ".enabled", "is required");
            } else if (c.critical()) {
                if (!r.enabled()) errors.put(field + ".enabled", c.label() + " is always sent and cannot be switched off");
            } else {
                wanted.put(c, r.enabled());
            }
        }
        if (!errors.isEmpty()) throw new FieldValidationException(errors);
        Map<NotificationCategory, Boolean> before = preferences.of(userId);
        List<String> changed = new ArrayList<>();
        wanted.forEach((c, on) -> {
            if (before.get(c) != on) changed.add(c.name() + "=" + (on ? "on" : "off"));
            preferences.set(userId, c, on);
        });
        if (!changed.isEmpty()) {
            audit.record(userId, null, AuditAction.NOTIFICATION_PREFERENCES_CHANGED, "USER", userId, String.join(", ", changed));
        }
        return views(userId);
    }

    private List<NotificationPreferenceView> views(long userId) {
        Map<NotificationCategory, Boolean> mine = preferences.of(userId);
        List<NotificationPreferenceView> out = new ArrayList<>();
        for (NotificationCategory c : NotificationCategory.values()) {
            boolean locked = c.critical();
            out.add(new NotificationPreferenceView(c.name(), c.label(), c.description(), locked || mine.getOrDefault(c, true), locked, locked ? LOCKED_REASON : null));
        }
        return out;
    }

    private static NotificationCategory parse(String s) {
        try {
            return NotificationCategory.valueOf(s.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
