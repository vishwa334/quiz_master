package com.project.quizmasterbackend.apisec;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.security.interfaces.RSAPublicKey;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The device public keys the filter needs on every sealed call (spec 6.2 step 9, 9.6, 9.7). A key is accepted only while its state is ACTIVE or
 * RETIRING and its {@code expires_at} has not passed. Lookups are cached for at most {@code security.api.key-cache-ttl-seconds} (never more than 30)
 * so a revoked key stops working within that time (TM-3); a revoke or expiry on THIS instance evicts the entry at once. The cache is only ever
 * read by {@link ApiSecurityFilter}, which does not exist while {@code security.api.enabled} is false.
 */
@Component
public class ClientKeyCache {

    /** A device key as the filter needs it. */
    public record Key(String keyId, boolean signing, long userId, UUID deviceId, String status, long expiresAtMillis, RSAPublicKey publicKey, long loadedAtMillis) {
    }

    static final int MAX_ENTRIES = 20_000;
    static final long TOUCH_EVERY_MILLIS = 3_600_000L;

    private final JdbcTemplate jdbc;
    private final QmSecProperties config;
    private final Clock clock;
    private final Map<String, Key> cache = new ConcurrentHashMap<>();
    private final Map<String, Long> touched = new ConcurrentHashMap<>();

    public ClientKeyCache(JdbcTemplate jdbc, QmSecProperties config, Clock apiSecurityClock) {
        this.jdbc = jdbc;
        this.config = config;
        this.clock = apiSecurityClock;
    }

    private long ttlMillis() {
        return Math.min(Math.max(config.keyCacheTtlSeconds(), 1), 30) * 1000L;
    }

    /** The signing key with this id, if it is usable now. */
    public Optional<Key> signingKey(String keyId) {
        return find(keyId, true);
    }

    /** The encryption key with this id, if it is usable now. */
    public Optional<Key> encryptionKey(String keyId) {
        return find(keyId, false);
    }

    private Optional<Key> find(String keyId, boolean signing) {
        long now = clock.millis();
        Key k = cache.get(keyId);
        if (k == null || k.signing() != signing || now - k.loadedAtMillis() > ttlMillis()) {
            k = load(keyId, signing, now);
        }
        return k != null && k.expiresAtMillis() > now ? Optional.of(k) : Optional.empty();
    }

    private Key load(String keyId, boolean signing, long now) {
        List<Map<String, Object>> rows = jdbc.queryForList("select user_id, device_id, status, expires_at, public_key from client_public_keys "
                + "where key_id = ? and key_type = ? and status in ('ACTIVE', 'RETIRING')", keyId, signing ? "SIG" : "ENC");
        if (rows.isEmpty()) {
            cache.remove(keyId);
            return null;
        }
        Map<String, Object> r = rows.get(0);
        Timestamp exp = (Timestamp) r.get("expires_at");
        Key k = new Key(keyId, signing, ((Number) r.get("user_id")).longValue(), (UUID) r.get("device_id"), (String) r.get("status"),
                exp == null ? Long.MAX_VALUE : exp.getTime(), RsaKeys.parsePublicSpki((byte[]) r.get("public_key")), now);
        if (cache.size() >= MAX_ENTRIES) cache.clear();
        cache.put(keyId, k);
        return k;
    }

    /** A key set of this device changed state (revoked, expired, activated): forget its keys now. */
    public void evictDevice(UUID deviceId) {
        cache.values().removeIf(k -> k.deviceId().equals(deviceId));
    }

    public void clear() {
        cache.clear();
        touched.clear();
    }

    /** Records "last used" at most once an hour per key (spec 9.4): no write per call. */
    public void touch(Key key) {
        long now = clock.millis();
        Long last = touched.get(key.keyId());
        if (last != null && now - last < TOUCH_EVERY_MILLIS) return;
        if (touched.size() >= MAX_ENTRIES) touched.clear();
        touched.put(key.keyId(), now);
        jdbc.update("update client_public_keys set last_used_at = ? where key_id = ? and (last_used_at is null or last_used_at < ?)",
                new Timestamp(now), key.keyId(), new Timestamp(now - TOUCH_EVERY_MILLIS));
    }
}
