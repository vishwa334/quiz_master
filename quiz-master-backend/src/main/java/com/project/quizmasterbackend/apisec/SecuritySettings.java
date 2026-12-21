package com.project.quizmasterbackend.apisec;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.PlatformSetting;
import com.project.quizmasterbackend.repository.PlatformSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * The admin-editable part of the API security layer, stored in platform_setting (spec 9.5 and 12.3). Every value defaults to the server
 * configuration or to the spec default, so a platform without these rows behaves as before.
 *
 * <p>Admin settings may only tighten (TM-4): the effective mode of a group is the stricter of the server configuration and the admin setting
 * (report-only is weaker than enforce). A request for a weaker value than the server configuration is refused with 422 SEC_SETTING_WEAKER and
 * an audit row that stays even though the change is rolled back. Admin settings have no effect while {@code security.api.enabled} is false.
 */
@Service
public class SecuritySettings {

    public static final String MODE_GROUP1 = "security.mode.group1";
    public static final String MODE_GROUP2 = "security.mode.group2";
    public static final String AUTOSAVE_SIGN_ONLY = "security.autosaveSignOnly";
    public static final String DEVICE_LIMIT = "security.deviceLimit";
    public static final String CLIENT_KEY_LIFETIME_DAYS = "security.clientKeyLifetimeDays";
    public static final String RETIRING_GRACE_HOURS = "security.retiringGraceHours";

    public static final String CONFIG = "config";
    public static final int DEFAULT_DEVICE_LIMIT = 10;
    public static final int DEFAULT_KEY_LIFETIME_DAYS = 90;
    public static final int DEFAULT_RETIRING_GRACE_HOURS = 24;

    /** The stored admin values; modes and autosave are "config" (follow the server configuration) or a stricter value. */
    public record View(String modeGroup1, String modeGroup2, String autosaveSignOnly, int deviceLimit, int clientKeyLifetimeDays, int retiringGraceHours) {
    }

    /** What actually applies: the stricter of server configuration and admin setting. */
    public record Effective(String modeGroup1, String modeGroup2, boolean autosaveSignOnly) {
    }

    /** A request: null leaves a value as it is. */
    public record Update(String modeGroup1, String modeGroup2, String autosaveSignOnly, Integer deviceLimit, Integer clientKeyLifetimeDays,
                         Integer retiringGraceHours) {
        public boolean isEmpty() {
            return modeGroup1 == null && modeGroup2 == null && autosaveSignOnly == null && deviceLimit == null && clientKeyLifetimeDays == null
                    && retiringGraceHours == null;
        }
    }

    private final PlatformSettingRepository settings;
    private final SecurityAuditLog audit;
    private final QmSecProperties config;

    public SecuritySettings(PlatformSettingRepository settings, SecurityAuditLog audit, QmSecProperties config) {
        this.settings = settings;
        this.audit = audit;
        this.config = config;
    }

    public boolean enabled() {
        return config.enabled();
    }

    @Transactional(readOnly = true)
    public View view() {
        return new View(string(MODE_GROUP1, CONFIG), string(MODE_GROUP2, CONFIG), string(AUTOSAVE_SIGN_ONLY, CONFIG),
                integer(DEVICE_LIMIT, DEFAULT_DEVICE_LIMIT), integer(CLIENT_KEY_LIFETIME_DAYS, DEFAULT_KEY_LIFETIME_DAYS),
                integer(RETIRING_GRACE_HOURS, DEFAULT_RETIRING_GRACE_HOURS));
    }

    @Transactional(readOnly = true)
    public Effective effective() {
        return effectiveOf(view(), config);
    }

    /** How long the filter may reuse the effective modes (a change by an admin on this instance is seen at once; on another within this time). */
    static final long EFFECTIVE_CACHE_NANOS = 5_000_000_000L;
    private volatile Effective cachedEffective;
    private volatile long cachedAtNanos;

    /** {@link #effective()} for the per-request filter: at most one database read every 5 seconds. */
    public Effective effectiveCached() {
        Effective e = cachedEffective;
        long now = System.nanoTime();
        if (e != null && now - cachedAtNanos < EFFECTIVE_CACHE_NANOS) return e;
        e = effective();
        cachedEffective = e;
        cachedAtNanos = now;
        return e;
    }

    public void forgetCachedEffective() {
        cachedEffective = null;
    }

    /** The stricter of the server configuration and the stored admin values. */
    static Effective effectiveOf(View v, QmSecProperties config) {
        return new Effective(stricter(config.mode().group1(), v.modeGroup1()), stricter(config.mode().group2(), v.modeGroup2()),
                !"false".equals(v.autosaveSignOnly()) && config.autosaveSignOnly());
    }

    /** Applies a request. Throws FieldValidationException (400) for an out-of-range value, SecException SEC_SETTING_WEAKER (422) for a weaker mode. */
    @Transactional
    public View update(Update r, long actorUserId) {
        if (r == null || r.isEmpty()) return view();
        // 1. every value is checked before anything is written
        View current = view();
        checkMode("securityModeGroup1", MODE_GROUP1, config.mode().group1(), current.modeGroup1(), r.modeGroup1(), actorUserId);
        checkMode("securityModeGroup2", MODE_GROUP2, config.mode().group2(), current.modeGroup2(), r.modeGroup2(), actorUserId);
        checkAutosave(current.autosaveSignOnly(), r.autosaveSignOnly(), actorUserId);
        checkRange("securityDeviceLimit", r.deviceLimit(), 1, 20);
        checkRange("securityClientKeyLifetimeDays", r.clientKeyLifetimeDays(), 7, 90);
        checkRange("securityRetiringGraceHours", r.retiringGraceHours(), 1, 24);
        // 2. write what changed, with one audit row per changed setting
        View before = current;
        write(MODE_GROUP1, before.modeGroup1(), r.modeGroup1(), actorUserId);
        write(MODE_GROUP2, before.modeGroup2(), r.modeGroup2(), actorUserId);
        write(AUTOSAVE_SIGN_ONLY, before.autosaveSignOnly(), r.autosaveSignOnly(), actorUserId);
        write(DEVICE_LIMIT, Integer.toString(before.deviceLimit()), r.deviceLimit() == null ? null : r.deviceLimit().toString(), actorUserId);
        write(CLIENT_KEY_LIFETIME_DAYS, Integer.toString(before.clientKeyLifetimeDays()),
                r.clientKeyLifetimeDays() == null ? null : r.clientKeyLifetimeDays().toString(), actorUserId);
        write(RETIRING_GRACE_HOURS, Integer.toString(before.retiringGraceHours()),
                r.retiringGraceHours() == null ? null : r.retiringGraceHours().toString(), actorUserId);
        forgetCachedEffective();
        return view();
    }

    // ---------------------------------------------------------------- validation

    private void checkMode(String field, String key, String configured, String stored, String requested, long actor) {
        if (requested == null) return;
        String v = requested.trim();
        if (v.equals(stored)) return;                 // not a change (a screen that sends every value back must not trip over an old, now ineffective, value)
        if (!v.equals(CONFIG) && !v.equals(QmSecProperties.ENFORCE) && !v.equals(QmSecProperties.REPORT_ONLY)) {
            throw new FieldValidationException(field, "Use config, report-only or enforce");
        }
        if (v.equals(QmSecProperties.REPORT_ONLY) && QmSecProperties.ENFORCE.equals(configured)) refuseWeaker(key, configured, v, actor);
    }

    private void checkAutosave(String stored, String requested, long actor) {
        if (requested == null) return;
        String v = requested.trim();
        if (v.equals(stored)) return;
        if (!v.equals(CONFIG) && !v.equals("false") && !v.equals("true")) {
            throw new FieldValidationException("securityAutosaveSignOnly", "Use config or false");
        }
        // "false" is the stricter value (autosave stays encrypted); "true" is accepted only where the server configuration already says true
        if (v.equals("true") && !config.autosaveSignOnly()) refuseWeaker(AUTOSAVE_SIGN_ONLY, "false", v, actor);
    }

    private static void checkRange(String field, Integer value, int min, int max) {
        if (value != null && (value < min || value > max)) throw new FieldValidationException(field, "Use a number from " + min + " to " + max);
    }

    private void refuseWeaker(String key, String configured, String requested, long actor) {
        audit.recordIndependent(SecurityAuditLog.Entry.of(SecurityAuditLog.SETTING_REJECTED_WEAKER).actor(actor).user(actor)
                .detail(key + ": requested " + requested + " is weaker than server configuration " + configured));
        throw new SecException(SecCode.SEC_SETTING_WEAKER);
    }

    // ---------------------------------------------------------------- storage

    private void write(String key, String current, String requested, long actor) {
        if (requested == null) return;
        String value = requested.trim();
        if (value.equals(current)) return;
        PlatformSetting row = settings.findById(key).orElseGet(() -> {
            PlatformSetting s = new PlatformSetting();
            s.setKey(key);
            return s;
        });
        row.setValue(value);
        row.setUpdatedBy(actor);
        row.setUpdatedAt(Instant.now());
        settings.save(row);
        audit.record(SecurityAuditLog.Entry.of(SecurityAuditLog.SETTING_CHANGED).actor(actor).user(actor).detail(key + ": " + current + " -> " + value));
    }

    private String string(String key, String fallback) {
        return settings.findById(key).map(s -> s.getValue().trim()).orElse(fallback);
    }

    private int integer(String key, int fallback) {
        return settings.findById(key).map(s -> {
            try {
                return Integer.parseInt(s.getValue().trim());
            } catch (NumberFormatException e) {
                return fallback;
            }
        }).orElse(fallback);
    }

    /** report-only is weaker than enforce; "config" or a missing value means the configured one. */
    static String stricter(String configured, String admin) {
        if (QmSecProperties.ENFORCE.equals(admin) || QmSecProperties.ENFORCE.equals(configured)) return QmSecProperties.ENFORCE;
        return QmSecProperties.REPORT_ONLY;
    }
}
