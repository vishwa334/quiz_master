package com.project.quizmasterbackend.support;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Validation of the creator profile fields; each method returns the cleaned value or records an error under its field name. */
public final class CreatorProfileRules {

    public static final int MAX_DISPLAY_NAME = 100;
    public static final int MAX_BIO = 1000;
    public static final int MAX_QUALIFICATIONS = 500;
    public static final int MAX_SUBJECTS = 10;
    public static final int MAX_SUBJECT_LENGTH = 40;
    public static final int MAX_URL = 255;

    private static final Set<String> YOUTUBE_HOSTS = Set.of("youtube.com", "youtu.be");
    private static final Set<String> LINKEDIN_HOSTS = Set.of("linkedin.com");

    private CreatorProfileRules() {
    }

    /** Null when blank. Control characters other than line breaks are removed. */
    public static String text(String raw, int max, String field, Map<String, String> errors) {
        if (raw == null) return null;
        String t = raw.replaceAll("[\\p{Cntrl}&&[^\\n\\r\\t]]", "").trim();
        if (t.isEmpty()) return null;
        if (t.length() > max) {
            errors.put(field, "must be " + max + " characters or fewer");
            return null;
        }
        return t;
    }

    public static String displayName(String raw, Map<String, String> errors) {
        String t = raw == null ? "" : raw.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) {
            errors.put("displayName", "is required");
            return null;
        }
        if (t.length() > MAX_DISPLAY_NAME) {
            errors.put("displayName", "must be " + MAX_DISPLAY_NAME + " characters or fewer");
            return null;
        }
        return t;
    }

    /** At most 10 tags of 1-40 characters; blanks are dropped and duplicates (ignoring case) kept once. */
    public static List<String> subjects(List<String> raw, Map<String, String> errors) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        Set<String> seen = new java.util.HashSet<>();
        for (String s : raw) {
            if (s == null) continue;
            String t = s.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
            if (t.isEmpty()) continue;
            if (t.length() > MAX_SUBJECT_LENGTH) {
                errors.put("subjects", "each subject must be " + MAX_SUBJECT_LENGTH + " characters or fewer");
                return out;
            }
            if (seen.add(t.toLowerCase(Locale.ROOT))) out.add(t);
        }
        if (out.size() > MAX_SUBJECTS) {
            errors.put("subjects", "at most " + MAX_SUBJECTS + " subjects");
        }
        return out;
    }

    /** Any https address. */
    public static String websiteUrl(String raw, Map<String, String> errors) {
        return link(raw, "links.website", null, errors);
    }

    /** https address on youtube.com (any sub-domain) or youtu.be. */
    public static String youtubeUrl(String raw, Map<String, String> errors) {
        return link(raw, "links.youtube", YOUTUBE_HOSTS, errors);
    }

    /** https address on linkedin.com (any sub-domain). */
    public static String linkedinUrl(String raw, Map<String, String> errors) {
        return link(raw, "links.linkedin", LINKEDIN_HOSTS, errors);
    }

    /**
     * https only (no http, javascript:, data: ...), a real host name, no user info, no spaces, at most 255
     * characters. With allowedHosts the host must be one of them or a sub-domain of one. Null when blank.
     */
    static String link(String raw, String field, Set<String> allowedHosts, Map<String, String> errors) {
        if (raw == null || raw.isBlank()) return null;
        String url = raw.trim();
        String problem = linkProblem(url, allowedHosts);
        if (problem != null) {
            errors.put(field, problem);
            return null;
        }
        return url;
    }

    static String linkProblem(String url, Set<String> allowedHosts) {
        if (url.length() > MAX_URL) return "must be " + MAX_URL + " characters or fewer";
        if (!url.regionMatches(true, 0, "https://", 0, 8)) return "must start with https://";
        if (url.chars().anyMatch(c -> c <= ' ' || c == 127)) return "must not contain spaces";
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            return "is not a valid address";
        }
        String host = uri.getHost();
        if (host == null || uri.getUserInfo() != null || !host.contains(".") || host.startsWith(".") || host.endsWith(".")) {
            return "is not a valid address";
        }
        if (allowedHosts != null) {
            String h = host.toLowerCase(Locale.ROOT);
            boolean ok = allowedHosts.stream().anyMatch(a -> h.equals(a) || h.endsWith("." + a));
            if (!ok) return "must be a link on " + String.join(" or ", allowedHosts);
        }
        return null;
    }

    /** Field to message, in insertion order. */
    public static Map<String, String> newErrors() {
        return new LinkedHashMap<>();
    }
}
