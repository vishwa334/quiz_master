package com.project.quizmasterbackend.support;

import java.util.Locale;
import java.util.function.Predicate;

/** Organisation slug: lower-case name, every run of non-alphanumerics becomes "-", suffix -2, -3... on a clash. */
public final class SlugGenerator {

    static final int MAX_BASE = 100; // column is 120, leave room for the numeric suffix

    private SlugGenerator() {
    }

    public static String slugify(String name) {
        String base = name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (base.length() > MAX_BASE) base = base.substring(0, MAX_BASE).replaceAll("-+$", "");
        return base.isEmpty() ? "org" : base;
    }

    public static String unique(String name, Predicate<String> exists) {
        String base = slugify(name);
        String candidate = base;
        for (int n = 2; exists.test(candidate); n++) {
            candidate = base + "-" + n;
        }
        return candidate;
    }
}
