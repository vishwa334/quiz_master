package com.project.quizmasterbackend.apisec;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Idempotency of retried submits, checkouts and bulk commits (spec 11, TM-2), in the table {@code api_idempotency}. A key belongs to one person and is
 * bound to method, canonical path, canonical query and the SHA-256 of the plaintext body: the same key with anything else is refused, never replayed.
 * Nothing calls this class while {@code security.api.enabled} is false (the filter does not exist then).
 */
@Component
public class IdempotencyStore {

    public static final int MAX_STORED_BODY = 64 * 1024;
    public static final Duration TAKE_OVER_AFTER = Duration.ofSeconds(60);
    public static final Duration KEEP = Duration.ofHours(24);

    public enum Kind { PROCEED, TOOK_OVER, REPLAY, IN_PROGRESS, REUSED }

    /** What {@link #begin} decided; for REPLAY the stored status, content type and body (body null when it was larger than 64 KiB). */
    public record Decision(Kind kind, int status, String contentType, byte[] body) {
        static Decision of(Kind kind) {
            return new Decision(kind, 0, null, null);
        }
    }

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public IdempotencyStore(JdbcTemplate jdbc, Clock apiSecurityClock) {
        this.jdbc = jdbc;
        this.clock = apiSecurityClock;
    }

    /** Step 13 of spec 6.2: claim the key, or tell what to do instead of running the handler. */
    public Decision begin(long userId, UUID key, String method, String path, String query, byte[] bodySha256) {
        Instant now = clock.instant();
        for (int attempt = 0; attempt < 3; attempt++) {
            int inserted = jdbc.update("insert into api_idempotency (user_id, idem_key, method, path, query, body_sha256, state, created_at, expires_at) "
                    + "values (?, ?, ?, ?, ?, ?, 'IN_PROGRESS', ?, ?) on conflict (user_id, idem_key) do nothing",
                    userId, key, method, path, query, bodySha256, Timestamp.from(now), Timestamp.from(now.plus(KEEP)));
            if (inserted == 1) return Decision.of(Kind.PROCEED);
            List<Map<String, Object>> rows = jdbc.queryForList("select method, path, query, body_sha256, state, response_status, response_content_type, response_body, created_at "
                    + "from api_idempotency where user_id = ? and idem_key = ?", userId, key);
            if (rows.isEmpty()) continue;                            // deleted between the two statements: claim it now
            Map<String, Object> r = rows.get(0);
            if (!method.equals(r.get("method")) || !path.equals(r.get("path")) || !query.equals(r.get("query"))
                    || !Arrays.equals(bodySha256, (byte[]) r.get("body_sha256"))) {
                return Decision.of(Kind.REUSED);
            }
            if ("COMPLETED".equals(r.get("state"))) {
                return new Decision(Kind.REPLAY, ((Number) r.get("response_status")).intValue(), (String) r.get("response_content_type"), (byte[]) r.get("response_body"));
            }
            Instant created = ((Timestamp) r.get("created_at")).toInstant();
            if (created.isBefore(now.minus(TAKE_OVER_AFTER))) {
                int took = jdbc.update("update api_idempotency set created_at = ? where user_id = ? and idem_key = ? and state = 'IN_PROGRESS' and created_at < ?",
                        Timestamp.from(now), userId, key, Timestamp.from(now.minus(TAKE_OVER_AFTER)));
                if (took == 1) return Decision.of(Kind.TOOK_OVER);
            }
            return Decision.of(Kind.IN_PROGRESS);
        }
        return Decision.of(Kind.IN_PROGRESS);
    }

    /** The handler finished below 500: store the outcome (a body over 64 KiB is not stored; the replay then has the status and an empty body). */
    public void complete(long userId, UUID key, int status, String contentType, byte[] body) {
        byte[] stored = body != null && body.length > 0 && body.length <= MAX_STORED_BODY ? body : null;
        jdbc.update("update api_idempotency set state = 'COMPLETED', response_status = ?, response_content_type = ?, response_body = ? where user_id = ? and idem_key = ?",
                status, contentType, stored, userId, key);
    }

    /** The handler failed (500 or more, or an exception): free the key so a retry can run. */
    public void release(long userId, UUID key) {
        jdbc.update("delete from api_idempotency where user_id = ? and idem_key = ? and state = 'IN_PROGRESS'", userId, key);
    }

    /** Removes records older than 24 hours; returns how many. */
    public int purge(Instant now) {
        return jdbc.update("delete from api_idempotency where expires_at < ?", Timestamp.from(now));
    }
}
