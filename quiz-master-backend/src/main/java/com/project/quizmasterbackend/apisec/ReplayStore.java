package com.project.quizmasterbackend.apisec;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;

/**
 * The replay store of qm-sec/1 (spec 10.3): a normal PostgreSQL table {@code api_nonces}. A nonce is stored only AFTER its signature verified
 * (TM-1), by one statement {@code INSERT ... ON CONFLICT DO NOTHING}; row count 1 means first use, 0 means replay. Nothing calls this class
 * while {@code security.api.enabled} is false.
 */
@Component
public class ReplayStore {

    private final JdbcTemplate jdbc;

    public ReplayStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** True when this nonce was not seen before (and is now remembered until {@code expiresAt}). */
    public boolean firstSeen(byte[] nonceHash, String keyId, Instant expiresAt) {
        return jdbc.update("insert into api_nonces (nonce_hash, key_id, expires_at) values (?, ?, ?) on conflict (nonce_hash) do nothing",
                nonceHash, keyId, Timestamp.from(expiresAt)) == 1;
    }

    /** Removes expired nonces in batches of 5 000 (spec 10.3); returns how many were removed. */
    public int purge(Instant now) {
        int total = 0, n;
        do {
            n = jdbc.update("delete from api_nonces where ctid in (select ctid from api_nonces where expires_at < ? limit 5000)", Timestamp.from(now));
            total += n;
        } while (n >= 5000);
        return total;
    }
}
