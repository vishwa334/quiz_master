package com.project.quizmasterbackend.support;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Rules for a creator's public link (the {slug} in /creator/{slug}): format, reserved words, suggestions, and the
 * "one change per 30 days" rule. Pure functions, no database: uniqueness is checked by the service.
 */
public final class CreatorSlugs {

    public static final int MIN_LENGTH = 3;
    public static final int MAX_LENGTH = 40;
    public static final int CHANGE_INTERVAL_DAYS = 30;

    /** Words that are routes of the web app (or would look official) and can never be a creator's link. */
    public static final Set<String> RESERVED = Set.of(
            "admin", "api", "login", "register", "logout", "creator", "creators", "college", "colleges", "quiz",
            "quizzes", "explore", "about", "pricing", "contact", "terms", "privacy", "refund-policy",
            "become-a-creator", "college-registration", "profile", "student", "teacher", "settings", "help",
            "support", "static", "media", "www", "quizmaster");

    /** a-z, 0-9 and single hyphens inside; 3-40 characters. */
    private static final Pattern FORMAT = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    /** Why a link cannot be used. */
    public enum Problem {
        INVALID("Use 3 to 40 lowercase letters, numbers or hyphens (no leading, trailing or double hyphen)"),
        RESERVED("This link is reserved, please choose another"),
        TAKEN("This link is already taken"),
        CURRENT("This is already your link");

        private final String message;

        Problem(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }

    private CreatorSlugs() {
    }

    /** Trimmed and lower-cased, so "Priya-Maths " is read as "priya-maths". Null stays null. */
    public static String normalise(String raw) {
        return raw == null ? null : raw.trim().toLowerCase(Locale.ROOT);
    }

    /** Null when the (already normalised) slug is acceptable in form; INVALID or RESERVED otherwise. */
    public static Problem formatProblem(String slug) {
        if (slug == null || slug.length() < MIN_LENGTH || slug.length() > MAX_LENGTH || !FORMAT.matcher(slug).matches()) {
            return Problem.INVALID;
        }
        return RESERVED.contains(slug) ? Problem.RESERVED : null;
    }

    /**
     * A free link derived from the display name: letters and digits kept, every other run becomes "-", at most 40
     * characters; "-2", "-3"... is appended while the link is invalid, reserved or unavailable.
     *
     * @param unavailable true when the link is already taken (by a live link or an old one)
     */
    public static String suggest(String displayName, Predicate<String> unavailable) {
        String base = base(displayName);
        String candidate = base;
        for (int n = 2; formatProblem(candidate) != null || unavailable.test(candidate); n++) {
            String suffix = "-" + n;
            String head = base.length() + suffix.length() > MAX_LENGTH
                    ? base.substring(0, MAX_LENGTH - suffix.length()).replaceAll("-+$", "") : base;
            candidate = head + suffix;
        }
        return candidate;
    }

    static String base(String displayName) {
        String b = displayName == null ? "" : displayName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (b.length() > MAX_LENGTH) b = b.substring(0, MAX_LENGTH).replaceAll("-+$", "");
        if (b.length() < MIN_LENGTH) b = b.isEmpty() ? "creator-profile" : "creator-" + b;
        return b.length() > MAX_LENGTH ? b.substring(0, MAX_LENGTH).replaceAll("-+$", "") : b;
    }

    // ---------------------------------------------------------------- 30-day change rule (whole UTC days)

    /** First day (UTC) the creator may change the link again; null when it was never changed (change allowed now). */
    public static LocalDate nextChangeDate(Instant lastChangedAt) {
        return lastChangedAt == null ? null : lastChangedAt.atZone(ZoneOffset.UTC).toLocalDate().plusDays(CHANGE_INTERVAL_DAYS);
    }

    /** Allowed when the link was never changed, or at least 30 whole UTC days have passed since the last change. */
    public static boolean canChange(Instant lastChangedAt, LocalDate today) {
        LocalDate next = nextChangeDate(lastChangedAt);
        return next == null || !today.isBefore(next);
    }
}
