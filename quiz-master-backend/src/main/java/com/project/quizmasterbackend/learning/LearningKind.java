package com.project.quizmasterbackend.learning;

import java.util.Locale;
import java.util.Optional;

/** What a learning item is. The path word ("tutorial", "blog", "note") is used in public links: /learn/{word}/{slug}. */
public enum LearningKind {
    TUTORIAL("tutorial", "tutorials", "Tutorial"),
    BLOG("blog", "blogs", "Blog"),
    NOTE("note", "notes", "PDF note");

    private final String word;
    private final String plural;
    private final String label;

    LearningKind(String word, String plural, String label) {
        this.word = word;
        this.plural = plural;
        this.label = label;
    }

    public String word() {
        return word;
    }

    public String plural() {
        return plural;
    }

    public String label() {
        return label;
    }

    /** True for kinds that have a rich-text body (everything but a PDF note). */
    public boolean hasBody() {
        return this != NOTE;
    }

    /** "tutorial", "tutorials", "TUTORIAL"... in any case; empty when it is none of the kinds. */
    public static Optional<LearningKind> parse(String raw) {
        if (raw == null) return Optional.empty();
        String s = raw.trim().toLowerCase(Locale.ROOT);
        for (LearningKind k : values()) {
            if (k.word.equals(s) || k.plural.equals(s)) return Optional.of(k);
        }
        return Optional.empty();
    }
}
