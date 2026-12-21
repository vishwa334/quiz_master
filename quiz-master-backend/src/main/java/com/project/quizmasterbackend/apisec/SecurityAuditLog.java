package com.project.quizmasterbackend.apisec;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Writes the append-only {@code security_audit_log} (spec 9.6 and 15). Never put key material, secrets, bodies, tokens or query values into an entry.
 * {@link #record} joins the caller's transaction (the fact commits with the change it describes); {@link #recordIndependent} commits on its own, for
 * facts about a change that was refused and rolled back (for example SEC_SETTING_WEAKER).
 */
@Service
public class SecurityAuditLog {

    public static final String SETTING_CHANGED = "SETTING_CHANGED";
    public static final String SETTING_REJECTED_WEAKER = "SETTING_REJECTED_WEAKER";
    public static final String REPORT_ONLY_ENDING = "QMSEC_REPORT_ONLY_ENDING";
    public static final String REPORT_ONLY_OVERDUE = "QMSEC_REPORT_ONLY_OVERDUE";

    /** One audit fact. Use {@link #of} and the with-methods; unused parts stay null. */
    public record Entry(String event, Long actorUserId, Long userId, UUID deviceId, String sigKeyId, String encKeyId, String fromState,
                        String toState, String reason, String canonicalSha256, String ckid, String detail) {

        public static Entry of(String event) {
            return new Entry(event, null, null, null, null, null, null, null, null, null, null, null);
        }

        public Entry actor(Long id) {
            return new Entry(event, id, userId, deviceId, sigKeyId, encKeyId, fromState, toState, reason, canonicalSha256, ckid, detail);
        }

        public Entry user(Long id) {
            return new Entry(event, actorUserId, id, deviceId, sigKeyId, encKeyId, fromState, toState, reason, canonicalSha256, ckid, detail);
        }

        public Entry device(UUID id) {
            return new Entry(event, actorUserId, userId, id, sigKeyId, encKeyId, fromState, toState, reason, canonicalSha256, ckid, detail);
        }

        public Entry keys(String sigKid, String encKid) {
            return new Entry(event, actorUserId, userId, deviceId, sigKid, encKid, fromState, toState, reason, canonicalSha256, ckid, detail);
        }

        public Entry transition(String from, String to, String why) {
            return new Entry(event, actorUserId, userId, deviceId, sigKeyId, encKeyId, from, to, why, canonicalSha256, ckid, detail);
        }

        public Entry evidence(String canonicalSha256, String ckid) {
            return new Entry(event, actorUserId, userId, deviceId, sigKeyId, encKeyId, fromState, toState, reason, canonicalSha256, ckid, detail);
        }

        public Entry detail(String text) {
            return new Entry(event, actorUserId, userId, deviceId, sigKeyId, encKeyId, fromState, toState, reason, canonicalSha256, ckid, text);
        }
    }

    private final JdbcTemplate jdbc;

    public SecurityAuditLog(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void record(Entry e) {
        insert(e);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependent(Entry e) {
        insert(e);
    }

    private void insert(Entry e) {
        jdbc.update("insert into security_audit_log (event, actor_user_id, user_id, device_id, sig_key_id, enc_key_id, from_state, to_state, reason, "
                        + "canonical_sha256, ckid, detail) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                e.event(), e.actorUserId(), e.userId(), e.deviceId(), e.sigKeyId(), e.encKeyId(), e.fromState(), e.toState(), e.reason(),
                e.canonicalSha256(), e.ckid(), e.detail() == null ? null : e.detail().length() > 500 ? e.detail().substring(0, 500) : e.detail());
    }
}
