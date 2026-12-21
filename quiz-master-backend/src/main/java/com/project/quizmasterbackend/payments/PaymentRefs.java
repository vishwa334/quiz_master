package com.project.quizmasterbackend.payments;

import java.security.SecureRandom;

/** Payment references like QP-7K3D-9XPA (no look-alike characters), safe to print on a receipt and to quote to support. */
public final class PaymentRefs {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private PaymentRefs() {
    }

    public static String next() {
        StringBuilder b = new StringBuilder("QP-");
        for (int i = 0; i < 8; i++) {
            if (i == 4) b.append('-');
            b.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return b.toString();
    }

    public static boolean valid(String ref) {
        return ref != null && ref.matches("QP-[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}");
    }
}
