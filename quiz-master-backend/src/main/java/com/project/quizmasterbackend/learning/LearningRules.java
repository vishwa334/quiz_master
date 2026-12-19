package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.support.QuizSlugs;
import com.project.quizmasterbackend.tenant.QuizActor;

import java.net.URI;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** The pure rules of learning content: field limits, who may use which visibility, whether a review is needed, video links. */
public final class LearningRules {

    public static final int MAX_TITLE = 200;
    public static final int MAX_SUMMARY = 500;
    public static final int MAX_TAGS = 10;
    public static final int MAX_TAG_LENGTH = 30;
    public static final int MAX_RELATED_QUIZZES = 10;
    public static final int MAX_DEPARTMENTS = 50;

    private static final Pattern TAG = Pattern.compile("^[a-z0-9][a-z0-9 \\-]*$");
    private static final Pattern YOUTUBE_ID = Pattern.compile("^[A-Za-z0-9_-]{11}$");

    private LearningRules() {
    }

    /** Which visibilities this kind of author may choose. College admin: whole college or departments; teacher: departments only. */
    public static Set<LearningVisibility> allowedVisibility(QuizActor actor) {
        return switch (actor.kind()) {
            case PLATFORM, CREATOR -> EnumSet.of(LearningVisibility.PUBLIC);
            case COLLEGE -> actor.manager() ? EnumSet.of(LearningVisibility.COLLEGE, LearningVisibility.DEPARTMENT)
                    : EnumSet.of(LearningVisibility.DEPARTMENT);
        };
    }

    public static LearningVisibility defaultVisibility(QuizActor actor) {
        return switch (actor.kind()) {
            case PLATFORM, CREATOR -> LearningVisibility.PUBLIC;
            case COLLEGE -> actor.manager() ? LearningVisibility.COLLEGE : LearningVisibility.DEPARTMENT;
        };
    }

    public static LearningOwnerType ownerType(QuizActor actor) {
        return switch (actor.kind()) {
            case PLATFORM -> LearningOwnerType.PLATFORM;
            case CREATOR -> LearningOwnerType.CREATOR;
            case COLLEGE -> LearningOwnerType.COLLEGE;
        };
    }

    /**
     * Does publishing this need the admin's approval? Only PUBLIC content of creators does (and only while the admin setting is on):
     * the platform's own content, college content and department content publish directly.
     */
    public static boolean needsReview(LearningOwnerType owner, LearningVisibility visibility, boolean requireReviewForPublic) {
        return requireReviewForPublic && owner == LearningOwnerType.CREATOR && visibility == LearningVisibility.PUBLIC;
    }

    public static String title(String raw) {
        String t = raw == null ? "" : raw.replaceAll("[\\r\\n\\t]+", " ").trim();
        if (t.isEmpty()) throw new FieldValidationException("title", "Give it a title");
        if (t.length() > MAX_TITLE) throw new FieldValidationException("title", "The title can have at most " + MAX_TITLE + " characters");
        return t;
    }

    public static String summary(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.replaceAll("[\\r\\n\\t]+", " ").trim();
        if (s.length() > MAX_SUMMARY) throw new FieldValidationException("summary", "The summary can have at most " + MAX_SUMMARY + " characters");
        return s;
    }

    /** Lower-case, trimmed, no repeats; at most 10 of at most 30 letters, digits, spaces or hyphens. */
    public static List<String> tags(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String t : raw) {
            if (t == null) continue;
            String n = t.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (n.isEmpty()) continue;
            if (n.length() > MAX_TAG_LENGTH || !TAG.matcher(n).matches()) {
                throw new FieldValidationException("tags", "A tag uses letters, digits, spaces or hyphens, up to " + MAX_TAG_LENGTH + " characters");
            }
            if (!out.contains(n)) out.add(n);
        }
        if (out.size() > MAX_TAGS) throw new FieldValidationException("tags", "At most " + MAX_TAGS + " tags");
        return out;
    }

    /** A custom link of the item: the same shape as a quiz link (3 to 80 lower-case letters, digits and single hyphens). */
    public static String slug(String raw) {
        String s = QuizSlugs.normalise(raw);
        if (!QuizSlugs.valid(s)) {
            throw new FieldValidationException("slug", "Use 3 to 80 lowercase letters, numbers or hyphens (no leading, trailing or double hyphen)");
        }
        return s;
    }

    /**
     * A YouTube link (watch, youtu.be or embed form) turned into its embed address https://www.youtube.com/embed/{id}; null for blank.
     * Anything else (other sites, other schemes, extra tricks) is a 400: videos are never raw HTML.
     */
    public static String videoUrl(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String v = raw.trim();
        String id = null;
        try {
            URI u = URI.create(v);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if (u.getUserInfo() == null && (scheme.equals("https") || scheme.equals("http")) && u.getPort() == -1) {
                String path = u.getPath() == null ? "" : u.getPath();
                if (host.equals("youtu.be")) {
                    id = path.startsWith("/") ? path.substring(1) : path;
                } else if (host.equals("youtube.com") || host.equals("www.youtube.com") || host.equals("m.youtube.com")) {
                    if (path.equals("/watch")) {
                        for (String pair : (u.getRawQuery() == null ? "" : u.getRawQuery()).split("&")) {
                            if (pair.startsWith("v=")) id = pair.substring(2);
                        }
                    } else if (path.startsWith("/embed/")) {
                        id = path.substring("/embed/".length());
                    }
                }
            }
        } catch (IllegalArgumentException e) {
            id = null;
        }
        if (id == null || !YOUTUBE_ID.matcher(id).matches()) {
            throw new FieldValidationException("videoUrl", "Use a YouTube link such as https://www.youtube.com/watch?v=...");
        }
        return "https://www.youtube.com/embed/" + id;
    }

    /** The uploaded file name without any folder part or control characters, at most 255 characters; null when nothing is left. */
    public static String fileName(String raw) {
        if (raw == null) return null;
        String n = raw.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").trim();
        if (n.length() > 255) n = n.substring(0, 255);
        return n.isEmpty() ? null : n;
    }

    /** A safe download name: the title (or the uploaded name) with only letters, digits, dots, hyphens and underscores, ending in .pdf. */
    public static String downloadName(String title, String originalName) {
        String base = originalName != null && !originalName.isBlank() ? originalName : title;
        if (base == null) base = "note";
        base = base.replaceAll("(?i)\\.pdf$", "").replaceAll("[^A-Za-z0-9._-]+", "-").replaceAll("^[-.]+|[-.]+$", "");
        if (base.length() > 80) base = base.substring(0, 80);
        if (base.isEmpty()) base = "note";
        return base + ".pdf";
    }
}
