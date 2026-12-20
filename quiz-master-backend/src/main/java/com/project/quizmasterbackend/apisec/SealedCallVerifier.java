package com.project.quizmasterbackend.apisec;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Verifies the seal of the two device calls that need one before the general filter of Phase 16.6 exists: {@code /activate} (sealed by the new,
 * PENDING signing key) and {@code /rotate} (sealed by the device's current ACTIVE signing key). It follows steps 6 to 11 of spec 6.2: header format,
 * clock window, key lookup (own device, right state, right type), signature over the canonical string built from the REAL request, and only then the
 * nonce (TM-1). Both calls are sign-only. Nothing here runs while {@code security.api.enabled} is false (the services refuse earlier).
 */
@Component
public class SealedCallVerifier {

    /** The verified call: the signing key id and the echoes the response needs. */
    public record Verified(String ckid, String rid, String cekid) {
    }

    private final JdbcTemplate jdbc;
    private final QmSecProperties config;
    private final ReplayStore replay;
    private final Clock clock;

    public SealedCallVerifier(JdbcTemplate jdbc, QmSecProperties config, ReplayStore replay, Clock apiSecurityClock) {
        this.jdbc = jdbc;
        this.config = config;
        this.replay = replay;
        this.clock = apiSecurityClock;
    }

    /**
     * @param keyStatus the state the signing key must be in: PENDING for activate, ACTIVE for rotate
     * @throws SecException with the code of the first failed step
     */
    public Verified verify(HttpServletRequest request, byte[] body, long userId, UUID deviceId, String keyStatus) {
        if (body.length > config.maxBodyBytes()) throw new SecException(SecCode.SEC_BODY_TOO_LARGE);
        RequestEnvelope env = RequestEnvelope.parse(name -> Collections.list(request.getHeaders(name)));
        if (env.encrypted()) throw new SecException(SecCode.SEC_ENVELOPE_INVALID);           // both calls are SIGN / SIGN (spec 12.4 row 9)
        String method = Canonicalizer.method(request.getMethod());
        String path = Canonicalizer.path(request.getRequestURI());
        String query = Canonicalizer.query(request.getQueryString());
        if (env.contentType() == null || !env.contentType().equals(request.getContentType())) throw new SecException(SecCode.SEC_ENVELOPE_INVALID);

        long now = clock.millis();
        if (Math.abs(env.ts() - now) > config.clockSkewSeconds() * 1000L) {
            throw new SecException(SecCode.SEC_STALE, Map.of("serverTime", Long.toString(now)));
        }
        // the key: a SIG key of this person and this device in the required state; a key of somebody else, a wrong state or an unknown id look the same
        List<Map<String, Object>> keys = jdbc.queryForList("select public_key, key_set_no from client_public_keys where key_id = ? and key_type = 'SIG' and user_id = ? and device_id = ? and status = ?",
                env.ckid(), userId, deviceId, keyStatus);
        if (keys.size() != 1) throw new SecException(SecCode.SEC_DEVICE_NOT_REGISTERED);
        if (env.cekid() != null) {
            int sameDevice = jdbc.queryForObject("select count(*) from client_public_keys where key_id = ? and key_type = 'ENC' and user_id = ? and device_id = ? and status in ('PENDING', 'ACTIVE', 'RETIRING')",
                    Integer.class, env.cekid(), userId, deviceId);
            if (sameDevice != 1) throw new SecException(SecCode.SEC_DEVICE_NOT_REGISTERED);
        }
        RSAPublicKey pub = RsaKeys.parsePublicSpki((byte[]) keys.get(0).get("public_key"));
        CanonicalString canonical = env.canonical(method, path, query, body);
        if (!QmSecCrypto.pssVerify(pub, canonical.bytes(), env.sig())) throw new SecException(SecCode.SEC_SIGNATURE_INVALID);
        // TM-1: the nonce is stored only now that the signature is good
        Instant expires = Instant.ofEpochMilli(Math.max(env.ts(), now)).plusSeconds(config.clockSkewSeconds() + 60L);
        if (!replay.firstSeen(env.nonceHash(), env.ckid(), expires)) throw new SecException(SecCode.SEC_REPLAY);
        return new Verified(env.ckid(), env.rid(), env.cekid());
    }
}
