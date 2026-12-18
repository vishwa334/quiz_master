package com.project.quizmasterbackend.support;

import java.security.SecureRandom;
import java.util.function.Predicate;

/** Department join code: 8 characters from an alphabet without look-alikes (no 0, O, 1, I). */
public final class JoinCodeGenerator {

    public static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    public static final int LENGTH = 8;

    private static final SecureRandom RANDOM = new SecureRandom();

    private JoinCodeGenerator() {
    }

    public static String generate() {
        StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    /** A code for which exists() is false (the database unique constraint is the final guard). */
    public static String unique(Predicate<String> exists) {
        String code;
        do {
            code = generate();
        } while (exists.test(code));
        return code;
    }
}
