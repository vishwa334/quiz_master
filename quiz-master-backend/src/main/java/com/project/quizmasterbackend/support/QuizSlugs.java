package com.project.quizmasterbackend.support;

import java.util.function.Predicate;

/** Quiz slug: 3-80 characters, lower-case letters, digits and single hyphens; unique per owning organisation. */
public final class QuizSlugs {

    public static final int MIN = 3;
    public static final int MAX = 80;
    public static final String PATTERN = "^[a-z0-9]+(-[a-z0-9]+)*$";
    static final int MAX_BASE = 70; // room for a "-123456" suffix

    private QuizSlugs() {
    }

    public static boolean valid(String slug) {
        return slug != null && slug.length() >= MIN && slug.length() <= MAX && slug.matches(PATTERN);
    }

    /** The base slug of a title ("quiz" when the title has no letters or digits or gives fewer than 3 characters). */
    public static String base(String title) {
        return base(title, "quiz");
    }

    public static String base(String title, String fallback) {
        String s = title == null ? "" : title.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (s.length() > MAX_BASE) s = s.substring(0, MAX_BASE).replaceAll("-+$", "");
        return s.length() < MIN ? fallback : s;
    }

    /** Base slug of the title, then -2, -3... until it is free. */
    public static String unique(String title, Predicate<String> exists) {
        return unique(title, "quiz", exists);
    }

    public static String unique(String title, String fallback, Predicate<String> exists) {
        String base = base(title, fallback);
        String candidate = base;
        for (int n = 2; exists.test(candidate); n++) candidate = base + "-" + n;
        return candidate;
    }
}
