package com.project.quizmasterbackend.apisec;

import java.util.List;

/** Header names of qm-sec/1 (spec 4.1 and 4.3) and the CORS lists of spec 4.7. */
public final class QmSecHeaders {

    private QmSecHeaders() {
    }

    public static final String VERSION = "QM-Sec-Version";
    public static final String ALG = "QM-Sec-Alg";
    public static final String KID = "QM-Sec-Kid";
    public static final String CKID = "QM-Sec-Ckid";
    public static final String CEKID = "QM-Sec-Cekid";
    public static final String TS = "QM-Sec-Ts";
    public static final String NONCE = "QM-Sec-Nonce";
    public static final String RID = "QM-Sec-Rid";
    public static final String CONTENT_TYPE = "QM-Sec-Content-Type";
    public static final String EK = "QM-Sec-Ek";
    public static final String IV = "QM-Sec-Iv";
    public static final String SIG = "QM-Sec-Sig";
    public static final String TICKET = "QM-Sec-Ticket";
    public static final String RESP_ID = "QM-Sec-Resp-Id";
    public static final String ROTATE = "QM-Sec-Rotate";
    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    public static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    /** Headers a browser may send (spec 4.7). */
    public static final List<String> CORS_ALLOWED = List.of(VERSION, ALG, KID, CKID, CEKID, TS, NONCE, RID, CONTENT_TYPE, EK, IV, SIG, TICKET, IDEMPOTENCY_KEY);

    /** Headers a browser script may read (spec 4.7). */
    public static final List<String> CORS_EXPOSED = List.of(VERSION, ALG, KID, CKID, CEKID, TS, RESP_ID, RID, CONTENT_TYPE, EK, IV, SIG, ROTATE,
            IDEMPOTENT_REPLAYED, "Retry-After");
}
