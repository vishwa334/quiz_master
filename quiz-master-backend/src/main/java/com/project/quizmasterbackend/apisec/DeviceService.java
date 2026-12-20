package com.project.quizmasterbackend.apisec;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.AccountEmails;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.MessageDigest;
import java.security.interfaces.RSAPublicKey;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Device keys of qm-sec/1 (spec 9): registration with proof of possession, activation with the encryption-key proof, rotation, listing, revoking
 * and the clean-up of expired key sets. Storage is the V20 tables; there is no column for a private key.
 *
 * <p><b>Switch.</b> While {@code security.api.enabled} is false every method that serves a request answers {@code SEC_NOT_ENABLED} before it reads or
 * writes anything, and the hooks other services call ({@link #revokeAllForUser}, {@link DeviceMaintenance}) return at once: no table is touched,
 * no email is queued.
 *
 * <p>State machine of a key set (spec 9.6): PENDING to ACTIVE (right proof) / EXPIRED (300 s) / REVOKED (3 wrong proofs, superseded, owner, admin,
 * system); ACTIVE to RETIRING (next set activated) / EXPIRED / REVOKED; RETIRING to EXPIRED / REVOKED. EXPIRED and REVOKED are final.
 */
@Service
public class DeviceService {

    public static final String EVENT_REGISTERED = "DEVICE_REGISTERED";
    public static final String EVENT_ROTATION = "DEVICE_ROTATION_REQUESTED";
    public static final String EVENT_ACTIVATED = "DEVICE_ACTIVATED";
    public static final String EVENT_RETIRING = "DEVICE_RETIRING";
    public static final String EVENT_EXPIRED = "DEVICE_EXPIRED";
    public static final String EVENT_REVOKED = "DEVICE_REVOKED";
    public static final String EVENT_ACTIVATION_FAILED = "DEVICE_ACTIVATION_FAILED";

    static final int CHALLENGE_SECONDS = 300;
    static final int CHALLENGES_PER_HOUR = 10;
    static final int REGISTRATIONS_PER_HOUR = 5;
    static final int MAX_WRONG_PROOFS = 3;
    static final int DEFAULT_PAGE = 20;
    static final int MAX_PAGE = 50;

    /** The answer to a challenge request (spec 9.2 step 1). */
    public record Challenge(String challengeId, String challenge, String expiresAt) {
    }

    /** One public key of a registration: the id, the algorithm name and the SPKI DER in base64url. */
    public record KeyPart(String kid, String alg, String spki) {
    }

    /** The body of a registration or rotation (spec 9.2 step 3). */
    public record Registration(String challengeId, String label, KeyPart sigKey, KeyPart encKey, String popSig) {
    }

    /** The answer to an accepted registration or rotation (the key set is PENDING). */
    public record Registered(String deviceId, String status, String sigKid, String encKid, String encProof, String activateBy) {
    }

    /** A page of devices; {@code nextCursor} is null at the end. */
    public record Page(List<Map<String, Object>> items, String nextCursor) {
    }

    private record Parsed(String sigKid, String encKid, RSAPublicKey sigPub, RSAPublicKey encPub, byte[] sigSpki, byte[] encSpki) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final QmSecProperties config;
    private final SecuritySettings settings;
    private final SecurityAuditLog audit;
    private final UserRepository users;
    private final AccountEmails accountEmails;
    private final ReplayStore replay;
    private final Clock clock;
    private final ClientKeyCache keyCache;

    public DeviceService(JdbcTemplate jdbc, PlatformTransactionManager txManager, QmSecProperties config, SecuritySettings settings,
                         SecurityAuditLog audit, UserRepository users, AccountEmails accountEmails, ReplayStore replay, Clock apiSecurityClock, ClientKeyCache keyCache) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
        this.config = config;
        this.settings = settings;
        this.audit = audit;
        this.users = users;
        this.accountEmails = accountEmails;
        this.replay = replay;
        this.clock = apiSecurityClock;
        this.keyCache = keyCache;
    }

    public boolean enabled() {
        return config.enabled();
    }

    /** First line of every endpoint: 400 SEC_NOT_ENABLED while the switch is off. */
    public void requireEnabled() {
        if (!config.enabled()) throw new SecException(SecCode.SEC_NOT_ENABLED);
    }

    // ================================================================ challenge

    /** Spec 9.2 step 1. 10 per person per hour. */
    public Challenge createChallenge(long userId, String purpose) {
        requireEnabled();
        if (!"REGISTER".equals(purpose) && !"ROTATE".equals(purpose)) throw new FieldValidationException("purpose", "Use REGISTER or ROTATE");
        Instant now = clock.instant();
        return tx.execute(st -> {
            lockUser(userId);
            Map<String, Object> r = jdbc.queryForMap("select count(*) c, min(created_at) o from security_challenges where user_id = ? and created_at > ?",
                    userId, Timestamp.from(now.minus(Duration.ofHours(1))));
            if (((Number) r.get("c")).intValue() >= CHALLENGES_PER_HOUR) throw rateLimited(now, (Timestamp) r.get("o"));
            String id = QmSecCrypto.newUuid();
            byte[] challenge = QmSecCrypto.randomBytes(32);
            Instant expires = now.plusSeconds(CHALLENGE_SECONDS);
            // The challenge is kept as the random bytes themselves (not a hash): the server must rebuild the proof-of-possession string from it (spec 9.2).
            // It is single use, bound to this person and purpose, valid for 300 s, and is deleted by the clean-up job soon after.
            jdbc.update("insert into security_challenges (id, user_id, purpose, challenge_hash, created_at, expires_at) values (?, ?, ?, ?, ?, ?)",
                    UUID.fromString(id), userId, purpose, challenge, Timestamp.from(now), Timestamp.from(expires));
            return new Challenge(id, Base64Url.encode(challenge), iso(expires));
        });
    }

    // ================================================================ register

    /** Spec 9.2 step 3: validate, check the proof of possession, create the device with a PENDING key set and return the activation proof. */
    public Registered register(long userId, Registration r) {
        requireEnabled();
        String label = cleanLabel(r == null ? null : r.label(), true);
        Instant now = clock.instant();
        byte[] challenge = consumeChallenge(userId, r == null ? null : r.challengeId(), "REGISTER", now);
        return tx.execute(st -> {
            lockUser(userId);
            Parsed keys = parseKeys(r);
            verifyPop("REGISTER", r.challengeId(), challenge, null, keys, r.popSig());
            int limit = settings.view().deviceLimit();
            int active = jdbc.queryForObject("select count(distinct device_id) from client_public_keys where user_id = ? and status in ('PENDING', 'ACTIVE')", Integer.class, userId);
            if (active >= limit) throw new SecException(SecCode.SEC_DEVICE_LIMIT, Map.of("limit", Integer.toString(limit), "active", Integer.toString(active)));
            UUID deviceId = UUID.randomUUID();
            jdbc.update("insert into client_devices (id, user_id, label, created_at) values (?, ?, ?, ?)", deviceId, userId, label, Timestamp.from(now));
            Registered out = insertPendingSet(userId, deviceId, 1, keys, now);
            audit.record(SecurityAuditLog.Entry.of(EVENT_REGISTERED).actor(userId).user(userId).device(deviceId).keys(keys.sigKid(), keys.encKid())
                    .transition(null, "PENDING", "REGISTER"));
            return out;
        });
    }

    // ================================================================ rotate

    /**
     * Spec 9.3: register the next key set of an existing device as PENDING. The caller has already verified that the call was sealed by the device's
     * current ACTIVE signing key. A PENDING set that was never activated is revoked as SUPERSEDED.
     */
    public Registered rotate(long userId, UUID deviceId, Registration r) {
        requireEnabled();
        Instant now = clock.instant();
        byte[] challenge = consumeChallenge(userId, r == null ? null : r.challengeId(), "ROTATE", now);
        return tx.execute(st -> {
            lockUser(userId);
            if (jdbc.queryForObject("select count(*) from client_public_keys where device_id = ? and user_id = ? and status = 'ACTIVE'", Integer.class, deviceId, userId) == 0) {
                throw new SecException(SecCode.SEC_DEVICE_NOT_REGISTERED);
            }
            Parsed keys = parseKeys(r);
            verifyPop("ROTATE", r.challengeId(), challenge, deviceId.toString(), keys, r.popSig());
            for (Map<String, Object> older : jdbc.queryForList("select key_set_no from client_public_keys where device_id = ? and status = 'PENDING' and key_type = 'SIG'", deviceId)) {
                revokeSet(deviceId, userId, ((Number) older.get("key_set_no")).intValue(), "PENDING", "SUPERSEDED", userId, now);
            }
            int setNo = jdbc.queryForObject("select max(key_set_no) from client_public_keys where device_id = ?", Integer.class, deviceId) + 1;
            Registered out = insertPendingSet(userId, deviceId, setNo, keys, now);
            audit.record(SecurityAuditLog.Entry.of(EVENT_ROTATION).actor(userId).user(userId).device(deviceId).keys(keys.sigKid(), keys.encKid())
                    .transition(null, "PENDING", "ROTATE"));
            return out;
        });
    }

    // ================================================================ activate

    /**
     * Spec 9.2 step 4: the device returns the secret it decrypted with its new encryption key. {@code sigKid} is the PENDING signing key the call was
     * sealed with (already verified by {@link SealedCallVerifier}). Three wrong proofs revoke the set; a late proof expires it.
     *
     * @return the device in the JSON of spec 9.4
     */
    public Map<String, Object> activate(long userId, UUID deviceId, String sigKid, String encProofText) {
        requireEnabled();
        Instant now = clock.instant();
        Object[] outcome = tx.execute(st -> {
            Map<String, Object> key = firstRow("select key_set_no from client_public_keys where key_id = ? and device_id = ? and user_id = ? and key_type = 'SIG' and status = 'PENDING' for update",
                    sigKid, deviceId, userId);
            if (key == null) return new Object[]{false, null};
            int setNo = ((Number) key.get("key_set_no")).intValue();
            Map<String, Object> act = firstRow("select secret_hash, tries, expires_at from security_activation where device_id = ? and key_set_no = ? for update", deviceId, setNo);
            if (act == null) return new Object[]{false, null};
            if (!now.isBefore(((Timestamp) act.get("expires_at")).toInstant())) {
                expireSet(deviceId, userId, setNo, "PENDING", "ACTIVATION_TIMEOUT", now);
                return new Object[]{false, null};
            }
            byte[] proof = Base64Url.tryDecode(encProofText);
            boolean right = proof != null && proof.length == 32 && MessageDigest.isEqual(QmSecCrypto.sha256(proof), (byte[]) act.get("secret_hash"));
            if (!right) {
                int tries = ((Number) act.get("tries")).intValue() + 1;
                jdbc.update("update security_activation set tries = ? where device_id = ? and key_set_no = ?", tries, deviceId, setNo);
                if (tries >= MAX_WRONG_PROOFS) revokeSet(deviceId, userId, setNo, "PENDING", "ACTIVATION_FAILED", userId, now);
                return new Object[]{false, null};       // committed on purpose: the count of wrong proofs must survive the error answer
            }
            return new Object[]{true, promote(userId, deviceId, setNo, now)};
        });
        if (!(Boolean) outcome[0]) throw new SecException(SecCode.SEC_ACTIVATION_INVALID);
        @SuppressWarnings("unchecked") Map<String, Object> device = (Map<String, Object>) outcome[1];
        return device;
    }

    private Map<String, Object> promote(long userId, UUID deviceId, int setNo, Instant now) {
        Instant keyExpires = now.plus(Duration.ofDays(settings.view().clientKeyLifetimeDays()));
        Instant graceEnds = now.plus(Duration.ofHours(settings.view().retiringGraceHours()));
        // the previous ACTIVE set (rotation) retires first: at most one ACTIVE key of each type per device
        Map<String, Object> old = firstRow("select key_set_no from client_public_keys where device_id = ? and status = 'ACTIVE' and key_type = 'SIG'", deviceId);
        if (old != null) {
            int oldNo = ((Number) old.get("key_set_no")).intValue();
            jdbc.update("update client_public_keys set status = 'RETIRING', expires_at = ? where device_id = ? and key_set_no = ? and status = 'ACTIVE'", Timestamp.from(graceEnds), deviceId, oldNo);
            keyCache.evictDevice(deviceId);
            audit.record(setEntry(EVENT_RETIRING, deviceId, userId, oldNo).transition("ACTIVE", "RETIRING", "ROTATED"));
        }
        jdbc.update("update client_public_keys set status = 'ACTIVE', activated_at = ?, expires_at = ? where device_id = ? and key_set_no = ? and status = 'PENDING'",
                Timestamp.from(now), Timestamp.from(keyExpires), deviceId, setNo);
        jdbc.update("delete from security_activation where device_id = ? and key_set_no = ?", deviceId, setNo);
        audit.record(setEntry(EVENT_ACTIVATED, deviceId, userId, setNo).transition("PENDING", "ACTIVE", "ACTIVATED"));
        if (old == null) {          // the first key set of a new device: tell the person (after commit, never fails the call)
            String label = jdbc.queryForObject("select label from client_devices where id = ?", String.class, deviceId);
            users.findById(userId).ifPresent(u -> accountEmails.newDevice(u, label, now));
        }
        return one(deviceId, userId, false);
    }

    // ================================================================ list

    /** Spec 9.1: the person's own devices, newest first, cursor paged. */
    @Transactional(readOnly = true)
    public Page listOwn(long userId, String status, String cursor, Integer limit) {
        requireEnabled();
        return query(userId, status, cursor, limit, false);
    }

    /** Admin view: any person's devices (optional {@code userId}), newest first, cursor paged. */
    @Transactional(readOnly = true)
    public Page listAdmin(Long userId, String status, String cursor, Integer limit) {
        requireEnabled();
        return query(userId, status, cursor, limit, true);
    }

    // ================================================================ revoke

    /** The owner switches a device off (also used by sign-out, {@code logout} true). Idempotent; a device of somebody else is 404. */
    @Transactional
    public void revokeOwn(long userId, String deviceIdText, boolean logout) {
        requireEnabled();
        UUID deviceId = parse(deviceIdText);
        if (deviceId == null || jdbc.queryForObject("select count(*) from client_devices where id = ? and user_id = ?", Integer.class, deviceId, userId) == 0) {
            throw new NotFoundException("Device", deviceIdText);
        }
        revokeDevice(deviceId, userId, logout ? "LOGOUT" : "USER", userId, clock.instant());
    }

    /** An admin switches any person's device off. */
    @Transactional
    public void revokeAsAdmin(long adminId, String deviceIdText) {
        requireEnabled();
        UUID deviceId = parse(deviceIdText);
        Map<String, Object> d = deviceId == null ? null : firstRow("select user_id from client_devices where id = ?", deviceId);
        if (d == null) throw new NotFoundException("Device", deviceIdText);
        revokeDevice(deviceId, ((Number) d.get("user_id")).longValue(), "ADMIN", adminId, clock.instant());
    }

    /**
     * Password change or reset, account disabled: every device key of the person is revoked in the caller's transaction (spec 9.6).
     * Returns at once, touching nothing, while the switch is off.
     *
     * @param by SYSTEM_PASSWORD_CHANGE or SYSTEM_ACCOUNT_DISABLED
     */
    @Transactional
    public int revokeAllForUser(long userId, String by) {
        if (!config.enabled()) return 0;
        Instant now = clock.instant();
        int sets = 0;
        for (UUID deviceId : jdbc.query("select distinct device_id from client_public_keys where user_id = ? and status in ('PENDING', 'ACTIVE', 'RETIRING')",
                (rs, i) -> rs.getObject(1, UUID.class), userId)) {
            sets += revokeDevice(deviceId, userId, by, null, now);
        }
        return sets;
    }

    private int revokeDevice(UUID deviceId, long ownerId, String by, Long actorId, Instant now) {
        int sets = 0;
        for (Map<String, Object> s : jdbc.queryForList("select key_set_no, status from client_public_keys where device_id = ? and key_type = 'SIG' "
                + "and status in ('PENDING', 'ACTIVE', 'RETIRING') order by key_set_no for update", deviceId)) {
            revokeSet(deviceId, ownerId, ((Number) s.get("key_set_no")).intValue(), (String) s.get("status"), by, actorId, now);
            sets++;
        }
        return sets;
    }

    private void revokeSet(UUID deviceId, long ownerId, int setNo, String from, String by, Long actorId, Instant now) {
        jdbc.update("update client_public_keys set status = 'REVOKED', revoked_at = ?, revoked_by = ? where device_id = ? and key_set_no = ? and status = ?",
                Timestamp.from(now), by, deviceId, setNo, from);
        jdbc.update("delete from security_activation where device_id = ? and key_set_no = ?", deviceId, setNo);
        keyCache.evictDevice(deviceId);                    // spec 9.7: this instance stops accepting the key at once
        audit.record(setEntry(EVENT_REVOKED, deviceId, ownerId, setNo).actor(actorId).transition(from, "REVOKED", by));
    }

    private void expireSet(UUID deviceId, long ownerId, int setNo, String from, String why, Instant now) {
        jdbc.update("update client_public_keys set status = 'EXPIRED' where device_id = ? and key_set_no = ? and status = ?", deviceId, setNo, from);
        jdbc.update("delete from security_activation where device_id = ? and key_set_no = ?", deviceId, setNo);
        keyCache.evictDevice(deviceId);
        audit.record(setEntry(EVENT_EXPIRED, deviceId, ownerId, setNo).transition(from, "EXPIRED", why));
    }

    // ================================================================ clean-up

    /** What one run of the clean-up did. */
    public record Cleanup(int pendingExpired, int activeExpired, int retiringExpired, int nonces) {
    }

    /**
     * Moves key sets whose time is up to EXPIRED (PENDING after 300 s, ACTIVE at expires_at, RETIRING after the grace), and removes old challenges,
     * activation rows and nonces. Returns at once while the switch is off.
     */
    public Cleanup maintain(Instant now) {
        if (!config.enabled()) return new Cleanup(0, 0, 0, 0);
        int[] n = new int[3];
        String[] states = {"PENDING", "ACTIVE", "RETIRING"};
        for (int i = 0; i < states.length; i++) {
            String state = states[i];
            List<Map<String, Object>> due = jdbc.queryForList("select user_id, device_id, key_set_no from client_public_keys where key_type = 'SIG' and status = ? and expires_at < ? limit 500",
                    state, Timestamp.from(now));
            for (Map<String, Object> d : due) {
                tx.executeWithoutResult(st -> expireSet((UUID) d.get("device_id"), ((Number) d.get("user_id")).longValue(), ((Number) d.get("key_set_no")).intValue(), state,
                        state.equals("PENDING") ? "ACTIVATION_TIMEOUT" : state.equals("ACTIVE") ? "KEY_LIFETIME_OVER" : "GRACE_OVER", now));
                n[i]++;
            }
        }
        jdbc.update("delete from security_challenges where created_at < ?", Timestamp.from(now.minus(Duration.ofHours(2))));
        jdbc.update("delete from security_activation where expires_at < ?", Timestamp.from(now.minus(Duration.ofHours(1))));
        return new Cleanup(n[0], n[1], n[2], replay.purge(now));
    }

    // ================================================================ helpers

    private Registered insertPendingSet(long userId, UUID deviceId, int setNo, Parsed keys, Instant now) {
        Instant deadline = now.plusSeconds(CHALLENGE_SECONDS);
        jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status, created_at, expires_at) "
                + "values (?, ?, ?, ?, 'SIG', ?, 'PS256', 3072, 'PENDING', ?, ?)", userId, deviceId, setNo, keys.sigKid(), keys.sigSpki(), Timestamp.from(now), Timestamp.from(deadline));
        jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status, created_at, expires_at) "
                + "values (?, ?, ?, ?, 'ENC', ?, 'RSA-OAEP-256', 3072, 'PENDING', ?, ?)", userId, deviceId, setNo, keys.encKid(), keys.encSpki(), Timestamp.from(now), Timestamp.from(deadline));
        byte[] secret = QmSecCrypto.randomBytes(32);
        jdbc.update("insert into security_activation (device_id, key_set_no, secret_hash, tries, expires_at) values (?, ?, ?, 0, ?)",
                deviceId, setNo, QmSecCrypto.sha256(secret), Timestamp.from(deadline));
        String encProof = Base64Url.encode(QmSecCrypto.oaepWrap(keys.encPub(), secret));
        return new Registered(deviceId.toString(), "PENDING", keys.sigKid(), keys.encKid(), encProof, iso(deadline));
    }

    /** Single-use challenge (spec 9.2): the atomic UPDATE of the spec; row count 1 or SEC_CHALLENGE_INVALID. Also the hourly limit of registrations. */
    private byte[] consumeChallenge(long userId, String challengeId, String purpose, Instant now) {
        Map<String, Object> r = jdbc.queryForMap("select count(*) c, min(used_at) o from security_challenges where user_id = ? and used_at > ?",
                userId, Timestamp.from(now.minus(Duration.ofHours(1))));
        if (((Number) r.get("c")).intValue() >= REGISTRATIONS_PER_HOUR) throw rateLimited(now, (Timestamp) r.get("o"));
        UUID id = QmSec.isUuidV4(challengeId) ? UUID.fromString(challengeId) : null;
        if (id == null) throw new SecException(SecCode.SEC_CHALLENGE_INVALID);
        List<byte[]> rows = jdbc.query("update security_challenges set used_at = ? where id = ? and user_id = ? and purpose = ? and used_at is null and expires_at > ? returning challenge_hash",
                (rs, i) -> rs.getBytes(1), Timestamp.from(now), id, userId, purpose, Timestamp.from(now));
        if (rows.size() != 1) throw new SecException(SecCode.SEC_CHALLENGE_INVALID);
        return rows.get(0);
    }

    private Parsed parseKeys(Registration r) {
        if (r == null || r.sigKey() == null || r.encKey() == null || r.popSig() == null) throw new SecException(SecCode.SEC_REGISTRATION_INVALID);
        if (!"PS256".equals(r.sigKey().alg()) || !"RSA-OAEP-256".equals(r.encKey().alg())) throw new SecException(SecCode.SEC_REGISTRATION_INVALID);
        byte[] sigSpki = Base64Url.tryDecode(r.sigKey().spki()), encSpki = Base64Url.tryDecode(r.encKey().spki());
        if (sigSpki == null || encSpki == null) throw new SecException(SecCode.SEC_REGISTRATION_INVALID);
        RSAPublicKey sigPub, encPub;
        try {
            sigPub = RsaKeys.parsePublicSpki(sigSpki);
            encPub = RsaKeys.parsePublicSpki(encSpki);
        } catch (IllegalArgumentException e) {
            throw new SecException(SecCode.SEC_REGISTRATION_INVALID);
        }
        String sigKid = RsaKeys.clientKeyId(true, sigSpki), encKid = RsaKeys.clientKeyId(false, encSpki);
        if (!sigKid.equals(r.sigKey().kid()) || !encKid.equals(r.encKey().kid()) || java.util.Arrays.equals(sigSpki, encSpki)) throw new SecException(SecCode.SEC_REGISTRATION_INVALID);
        // The published TEST ONLY keys of the protocol spec are accepted only in automated tests (security.api.allow-test-keys).
        if (!config.allowTestKeys() && (RsaKeys.TEST_ONLY_FINGERPRINTS.contains(RsaKeys.spkiSha256(sigSpki)) || RsaKeys.TEST_ONLY_FINGERPRINTS.contains(RsaKeys.spkiSha256(encSpki)))) {
            throw new SecException(SecCode.SEC_REGISTRATION_INVALID);
        }
        if (jdbc.queryForObject("select count(*) from client_public_keys where key_id in (?, ?)", Integer.class, sigKid, encKid) > 0) throw new SecException(SecCode.SEC_REGISTRATION_INVALID);
        return new Parsed(sigKid, encKid, sigPub, encPub, sigSpki, encSpki);
    }

    private static void verifyPop(String tag, String challengeId, byte[] challenge, String deviceId, Parsed k, String popSigText) {
        byte[] popSig = Base64Url.tryDecode(popSigText);
        if (popSig == null || popSig.length != QmSec.RSA_BYTES) throw new SecException(SecCode.SEC_REGISTRATION_INVALID);
        CanonicalString pop = CanonicalString.proofOfPossession(tag, challengeId, Base64Url.encode(challenge), deviceId, k.sigKid(),
                RsaKeys.spkiSha256(k.sigSpki()), k.encKid(), RsaKeys.spkiSha256(k.encSpki()));
        if (!QmSecCrypto.pssVerify(k.sigPub(), pop.bytes(), popSig)) throw new SecException(SecCode.SEC_REGISTRATION_INVALID);
    }

    /** 1 to 60 printable characters (no control characters); the label is shown to the person and is not signed. */
    static String cleanLabel(String label, boolean required) {
        String l = label == null ? "" : label.strip();
        if (l.isEmpty() && !required) return l;
        if (l.isEmpty() || l.codePointCount(0, l.length()) > 60 || l.codePoints().anyMatch(Character::isISOControl)) {
            throw new FieldValidationException("label", "Use 1 to 60 characters");
        }
        return l;
    }

    private void lockUser(long userId) {
        jdbc.queryForList("select user_id from users where user_id = ? for update", userId);
    }

    private static SecException rateLimited(Instant now, Timestamp oldest) {
        int wait = oldest == null ? 60 : (int) Math.max(1, Duration.ofHours(1).minus(Duration.between(oldest.toInstant(), now)).toSeconds());
        return new SecException(SecCode.SEC_RATE_LIMITED, null, wait);
    }

    private SecurityAuditLog.Entry setEntry(String event, UUID deviceId, long ownerId, int setNo) {
        List<Map<String, Object>> keys = jdbc.queryForList("select key_type, key_id from client_public_keys where device_id = ? and key_set_no = ?", deviceId, setNo);
        String sig = null, enc = null;
        for (Map<String, Object> k : keys) {
            if ("SIG".equals(k.get("key_type"))) sig = (String) k.get("key_id");
            else enc = (String) k.get("key_id");
        }
        return SecurityAuditLog.Entry.of(event).user(ownerId).device(deviceId).keys(sig, enc);
    }

    private Map<String, Object> firstRow(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    static UUID parse(String text) {
        try {
            return text == null ? null : UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static String iso(Instant i) {
        return i == null ? null : DateTimeFormatter.ISO_INSTANT.format(i.truncatedTo(ChronoUnit.SECONDS));
    }

    private static String iso(Timestamp t) {
        return t == null ? null : iso(t.toInstant());
    }

    // ---------------------------------------------------------------- list query

    private Map<String, Object> one(UUID deviceId, long userId, boolean admin) {
        List<Map<String, Object>> rows = select(userId, null, null, deviceId, 1, admin);
        if (rows.isEmpty()) return null;
        rows.get(0).remove("_createdMicros");
        return rows.get(0);
    }

    private Page query(Long userId, String status, String cursor, Integer limit, boolean admin) {
        if (status != null && !status.isBlank() && !List.of("PENDING", "ACTIVE", "RETIRING", "EXPIRED", "REVOKED").contains(status)) {
            throw new FieldValidationException("status", "Use PENDING, ACTIVE, RETIRING, EXPIRED or REVOKED");
        }
        int size = limit == null ? DEFAULT_PAGE : limit;
        if (size < 1 || size > MAX_PAGE) throw new IllegalArgumentException("limit must be 1-" + MAX_PAGE);
        Object[] after = decodeCursor(cursor);
        List<Map<String, Object>> rows = select(userId, status == null || status.isBlank() ? null : status, after, null, size + 1, admin);
        String next = null;
        if (rows.size() > size) {
            rows = new ArrayList<>(rows.subList(0, size));
            Map<String, Object> last = rows.get(rows.size() - 1);
            next = Base64Url.encode((last.get("_createdMicros") + "." + last.get("deviceId")).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }
        rows.forEach(r -> r.remove("_createdMicros"));
        return new Page(rows, next);
    }

    private static Object[] decodeCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) return null;
        try {
            byte[] raw = Base64Url.tryDecode(cursor);
            if (raw == null) throw new IllegalArgumentException();
            String[] parts = new String(raw, java.nio.charset.StandardCharsets.US_ASCII).split("\\.", 2);
            long micros = Long.parseLong(parts[0]);
            return new Object[]{Timestamp.from(Instant.ofEpochSecond(Math.floorDiv(micros, 1_000_000L), Math.floorMod(micros, 1_000_000L) * 1000L)), UUID.fromString(parts[1])};
        } catch (RuntimeException e) {
            throw new FieldValidationException("cursor", "This page marker is not valid");
        }
    }

    /**
     * The devices with the key set that represents them: the ACTIVE one, else the PENDING one (a first registration), else the RETIRING one, else
     * the newest. Newest device first.
     */
    private List<Map<String, Object>> select(Long userId, String status, Object[] after, UUID deviceId, int fetch, boolean admin) {
        StringBuilder sql = new StringBuilder("with cur as (select distinct on (s.device_id) s.device_id, s.key_set_no, s.key_id, s.status, s.activated_at, s.expires_at, s.revoked_at, s.revoked_by, s.last_used_at "
                + "from client_public_keys s where s.key_type = 'SIG' order by s.device_id, case s.status when 'ACTIVE' then 0 when 'PENDING' then 1 when 'RETIRING' then 2 else 3 end, s.key_set_no desc) "
                + "select d.id, d.user_id, u.username, d.label, d.created_at, cur.key_id sig_kid, e.key_id enc_kid, cur.status, cur.activated_at, cur.expires_at, cur.revoked_at, cur.revoked_by, cur.last_used_at "
                + "from client_devices d join cur on cur.device_id = d.id join users u on u.user_id = d.user_id "
                + "left join client_public_keys e on e.device_id = d.id and e.key_set_no = cur.key_set_no and e.key_type = 'ENC' where 1 = 1");
        List<Object> args = new ArrayList<>();
        if (userId != null) {
            sql.append(" and d.user_id = ?");
            args.add(userId);
        }
        if (deviceId != null) {
            sql.append(" and d.id = ?");
            args.add(deviceId);
        }
        if (status != null) {
            sql.append(" and cur.status = ?");
            args.add(status);
        }
        if (after != null) {
            sql.append(" and (d.created_at, d.id) < (?, ?)");
            args.add(after[0]);
            args.add(after[1]);
        }
        sql.append(" order by d.created_at desc, d.id desc limit ?");
        args.add(fetch);
        return jdbc.query(sql.toString(), (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            String st = rs.getString("status");
            Instant created = rs.getTimestamp("created_at").toInstant();
            m.put("deviceId", rs.getObject("id", UUID.class).toString());
            if (admin) {
                m.put("userId", rs.getLong("user_id"));
                m.put("username", rs.getString("username"));
            }
            m.put("label", rs.getString("label"));
            m.put("status", st);
            m.put("sigKid", rs.getString("sig_kid"));
            m.put("encKid", rs.getString("enc_kid"));
            m.put("createdAt", iso(created));
            m.put("activatedAt", iso(rs.getTimestamp("activated_at")));
            m.put("expiresAt", "PENDING".equals(st) ? null : iso(rs.getTimestamp("expires_at")));
            m.put("lastUsedAt", iso(rs.getTimestamp("last_used_at")));
            m.put("revokedAt", iso(rs.getTimestamp("revoked_at")));
            m.put("revokedBy", rs.getString("revoked_by"));
            m.put("_createdMicros", created.getEpochSecond() * 1_000_000L + created.getNano() / 1000);
            return m;
        }, args.toArray());
    }
}
