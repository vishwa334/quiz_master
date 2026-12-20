package com.project.quizmasterbackend.apisec;

import java.util.Arrays;

/** A minimal DER reader, only to look at the algorithm identifier of a key (spki and PKCS#8 both start with it, after an optional version). */
final class Der {

    private Der() {
    }

    /** DER of the rsaEncryption algorithm identifier: SEQUENCE { OID 1.2.840.113549.1.1.1, NULL }. */
    static final byte[] RSA_ENCRYPTION_ALGID = {
            0x30, 0x0D, 0x06, 0x09, 0x2A, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xF7, 0x0D, 0x01, 0x01, 0x01, 0x05, 0x00};

    /** The raw bytes of the algorithm identifier SEQUENCE of a SubjectPublicKeyInfo, or null if it cannot be read. */
    static byte[] spkiAlgorithmIdentifier(byte[] der) {
        try {
            int[] outer = header(der, 0);                       // SEQUENCE
            if (der[0] != 0x30 || outer[0] + outer[1] != der.length) return null;
            return element(der, outer[0], 0x30);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The raw bytes of the algorithm identifier SEQUENCE of a PKCS#8 PrivateKeyInfo (after the INTEGER version), or null. */
    static byte[] pkcs8AlgorithmIdentifier(byte[] der) {
        try {
            int[] outer = header(der, 0);
            if (der[0] != 0x30 || outer[0] + outer[1] != der.length) return null;
            int pos = outer[0];
            int[] version = header(der, pos);                   // INTEGER
            if (der[pos] != 0x02) return null;
            pos += version[0] + version[1];
            return element(der, pos, 0x30);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static boolean isRsaEncryption(byte[] algorithmIdentifier) {
        return algorithmIdentifier != null && Arrays.equals(algorithmIdentifier, RSA_ENCRYPTION_ALGID);
    }

    /** Header length and content length of the element at pos. */
    private static int[] header(byte[] d, int pos) {
        int len = d[pos + 1] & 0xff;
        if (len < 0x80) return new int[]{2, len};
        int n = len & 0x7f;
        if (n == 0 || n > 3) throw new IllegalArgumentException("unsupported length");
        int value = 0;
        for (int i = 0; i < n; i++) value = (value << 8) | (d[pos + 2 + i] & 0xff);
        return new int[]{2 + n, value};
    }

    private static byte[] element(byte[] d, int pos, int tag) {
        if ((d[pos] & 0xff) != tag) return null;
        int[] h = header(d, pos);
        int end = pos + h[0] + h[1];
        if (end > d.length) return null;
        return Arrays.copyOfRange(d, pos, end);
    }
}
