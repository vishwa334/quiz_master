package com.project.quizmasterbackend.support;

import java.security.SecureRandom;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Verification codes printed on result cards (QM-7K3D-9XPA) and certificates (QC-7K3D-9XPA). Eight random characters from an
 * alphabet without look-alikes (no 0, 1, I, L, O, U), so a code can be read out or typed without mistakes. The prefix tells the
 * two kinds apart, so one lookup never has to search both tables. A code is a public reference, not a secret: it proves a
 * document exists and shows only what the public verification page shows.
 */
public final class VerificationCodes {

    public static final String RESULT_PREFIX = "QM";
    public static final String CERTIFICATE_PREFIX = "QC";
    static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    private VerificationCodes() {
    }

    public static String newResultCode() {
        return generate(RESULT_PREFIX);
    }

    public static String newCertificateCode() {
        return generate(CERTIFICATE_PREFIX);
    }

    /** n different codes of one kind. */
    public static Set<String> resultCodes(int n) {
        Set<String> out = new LinkedHashSet<>();
        while (out.size() < n) out.add(newResultCode());
        return out;
    }

    private static String generate(String prefix) {
        char[] body = new char[8];
        for (int i = 0; i < body.length; i++) body[i] = ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length()));
        return prefix + "-" + new String(body, 0, 4) + "-" + new String(body, 4, 4);
    }

    /**
     * What a person typed, made into the stored form: upper case, spaces and dashes ignored (QM7K3D9XPA or qm 7k3d 9xpa both work).
     * Null when it cannot be a code (so the caller answers "not found" without a database lookup).
     */
    public static String normalise(String typed) {
        if (typed == null) return null;
        String t = typed.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s-]", "");
        if (t.length() != 10) return null;
        String prefix = t.substring(0, 2);
        if (!prefix.equals(RESULT_PREFIX) && !prefix.equals(CERTIFICATE_PREFIX)) return null;
        for (int i = 2; i < t.length(); i++) {
            if (ALPHABET.indexOf(t.charAt(i)) < 0) return null;
        }
        return prefix + "-" + t.substring(2, 6) + "-" + t.substring(6);
    }

    public static boolean isCertificate(String normalised) {
        return normalised != null && normalised.startsWith(CERTIFICATE_PREFIX + "-");
    }
}
