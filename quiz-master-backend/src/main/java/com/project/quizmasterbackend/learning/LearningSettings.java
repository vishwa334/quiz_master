package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.PlatformSetting;
import com.project.quizmasterbackend.repository.PlatformSettingRepository;
import com.project.quizmasterbackend.services.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The platform settings of the learning phase, stored in platform_setting. Each defaults to the owner's decision (review for public
 * content, notes open to everyone, 20 MB notes, 500 MB of media per college), so nothing changes until an admin saves the screen.
 */
@Service
public class LearningSettings {

    public static final String REQUIRE_REVIEW = "requireReviewForPublic";
    public static final String REQUIRE_LOGIN_FOR_DOWNLOAD = "requireLoginForNoteDownload";
    public static final String NOTE_MAX_MB = "learningNoteMaxMb";
    public static final String COLLEGE_MEDIA_QUOTA_MB = "collegeMediaQuotaMb";

    /** Phase 13: whether the home page shows the learning rows (default yes). */
    public static final String HOME_ROWS_VISIBLE = "homeLearningRowsVisible";

    public static final int DEFAULT_NOTE_MAX_MB = 20;
    /** The upload size the server accepts at all (spring.servlet.multipart.max-file-size is 21 MB): the setting cannot go above it. */
    public static final int HARD_NOTE_MAX_MB = 20;
    public static final int DEFAULT_QUOTA_MB = 500;
    public static final int MAX_QUOTA_MB = 100_000;

    /** What the admin screen shows and saves. */
    public record View(boolean requireReviewForPublic, boolean requireLoginForNoteDownload, int learningNoteMaxMb, int collegeMediaQuotaMb) {
    }

    private final PlatformSettingRepository settings;
    private final AuditService audit;

    public LearningSettings(PlatformSettingRepository settings, AuditService audit) {
        this.settings = settings;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public boolean requireReviewForPublic() {
        return bool(REQUIRE_REVIEW, true);
    }

    @Transactional(readOnly = true)
    public boolean requireLoginForNoteDownload() {
        return bool(REQUIRE_LOGIN_FOR_DOWNLOAD, false);
    }

    @Transactional(readOnly = true)
    public boolean homeRowsVisible() {
        return bool(HOME_ROWS_VISIBLE, true);
    }

    /** Saves the home switch (audited with the other learning settings). */
    @Transactional
    public void setHomeRowsVisible(boolean visible, long actorUserId) {
        set(HOME_ROWS_VISIBLE, Boolean.toString(visible), actorUserId);
    }

    @Transactional(readOnly = true)
    public long noteMaxBytes() {
        return (long) number(NOTE_MAX_MB, DEFAULT_NOTE_MAX_MB, 1, HARD_NOTE_MAX_MB) * 1024 * 1024;
    }

    @Transactional(readOnly = true)
    public long collegeMediaQuotaBytes() {
        return (long) number(COLLEGE_MEDIA_QUOTA_MB, DEFAULT_QUOTA_MB, 1, MAX_QUOTA_MB) * 1024 * 1024;
    }

    @Transactional(readOnly = true)
    public View view() {
        return new View(requireReviewForPublic(), requireLoginForNoteDownload(),
                number(NOTE_MAX_MB, DEFAULT_NOTE_MAX_MB, 1, HARD_NOTE_MAX_MB), number(COLLEGE_MEDIA_QUOTA_MB, DEFAULT_QUOTA_MB, 1, MAX_QUOTA_MB));
    }

    /** Saves all four settings together (the screen sends them all), with one audit row. */
    @Transactional
    public View update(View request, long actorUserId) {
        if (request == null) throw new FieldValidationException("learningNoteMaxMb", "Settings are required");
        if (request.learningNoteMaxMb() < 1 || request.learningNoteMaxMb() > HARD_NOTE_MAX_MB) {
            throw new FieldValidationException("learningNoteMaxMb", "Use a size from 1 to " + HARD_NOTE_MAX_MB + " MB");
        }
        if (request.collegeMediaQuotaMb() < 1 || request.collegeMediaQuotaMb() > MAX_QUOTA_MB) {
            throw new FieldValidationException("collegeMediaQuotaMb", "Use a size from 1 to " + MAX_QUOTA_MB + " MB");
        }
        set(REQUIRE_REVIEW, Boolean.toString(request.requireReviewForPublic()), actorUserId);
        set(REQUIRE_LOGIN_FOR_DOWNLOAD, Boolean.toString(request.requireLoginForNoteDownload()), actorUserId);
        set(NOTE_MAX_MB, Integer.toString(request.learningNoteMaxMb()), actorUserId);
        set(COLLEGE_MEDIA_QUOTA_MB, Integer.toString(request.collegeMediaQuotaMb()), actorUserId);
        View now = view();
        audit.record(actorUserId, null, AuditAction.LEARNING_SETTINGS_UPDATED, "SETTINGS", null,
                "requireReviewForPublic=" + now.requireReviewForPublic() + ", requireLoginForNoteDownload=" + now.requireLoginForNoteDownload()
                        + ", learningNoteMaxMb=" + now.learningNoteMaxMb() + ", collegeMediaQuotaMb=" + now.collegeMediaQuotaMb());
        return now;
    }

    private boolean bool(String key, boolean fallback) {
        return settings.findById(key).map(s -> Boolean.parseBoolean(s.getValue().trim())).orElse(fallback);
    }

    private int number(String key, int fallback, int min, int max) {
        return settings.findById(key).map(s -> {
            try {
                int v = Integer.parseInt(s.getValue().trim());
                return v < min || v > max ? fallback : v;
            } catch (NumberFormatException e) {
                return fallback;
            }
        }).orElse(fallback);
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
