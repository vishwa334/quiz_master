package com.project.quizmasterbackend.apisec;

import java.util.regex.Pattern;

/** Constants of protocol qm-sec/1 (see docs/security/16.1-PROTOCOL-SPEC.md). */
public final class QmSec {

    private QmSec() {
    }

    public static final String VERSION = "qm-sec/1";

    /** The only two algorithm tuples of qm-sec/1 (spec 3.1). */
    public static final String ALG_ENCRYPTED = "A256GCM|RSA-OAEP-256|PS256";
    public static final String ALG_SIGN_ONLY = "-|-|PS256";

    /** Modulus and exponent of every key (spec 3.2). */
    public static final int RSA_BITS = 3072;
    public static final java.math.BigInteger RSA_EXPONENT = java.math.BigInteger.valueOf(65537);
    public static final int RSA_BYTES = RSA_BITS / 8;

    public static final int AES_KEY_BYTES = 32;
    public static final int GCM_IV_BYTES = 12;
    public static final int GCM_TAG_BITS = 128;
    public static final int PSS_SALT_BYTES = 32;
    public static final int NONCE_BYTES = 16;

    /** SHA-256 of the empty string, base64url (canonical line 17 of a request without body). */
    public static final String EMPTY_BODY_HASH = "47DEQpj8HBSa-_TImW-5JCeuQeRkm5NMpJWZG3hSuFU";

    /** Request/response ids: UUID version 4, lower case. */
    public static final Pattern UUID_V4 = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$");
    /** ts: milliseconds, decimal, no sign, no leading zero. */
    public static final Pattern TS = Pattern.compile("^[1-9][0-9]{0,15}$");
    public static final Pattern KEY_ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    public static final Pattern SERVER_KEY_ID = Pattern.compile("^srv-(enc|sign)-[0-9]{4}-[0-9]{2}-[0-9]{2}$");
    public static final Pattern CLIENT_SIG_KEY_ID = Pattern.compile("^dev-sig-[A-Za-z0-9_-]{22}$");
    public static final Pattern CLIENT_ENC_KEY_ID = Pattern.compile("^dev-enc-[A-Za-z0-9_-]{22}$");
    /** multipart plaintext type: exactly one space after the semicolon, boundary of 1 to 70 characters. */
    public static final Pattern MULTIPART_TYPE = Pattern.compile("^multipart/form-data; boundary=[0-9A-Za-z'()+_,./:=?-]{1,70}$");
    public static final String JSON_TYPE = "application/json";
    /** HTTP Content-Type of an encrypted body. */
    public static final String ENCRYPTED_CONTENT_TYPE = "application/qm-sec";

    /** Encoded lengths (spec section 2). */
    public static final int NONCE_CHARS = 22;
    public static final int IV_CHARS = 16;
    public static final int RSA_B64_CHARS = 512;

    public static boolean isUuidV4(String s) {
        return s != null && UUID_V4.matcher(s).matches();
    }
}
