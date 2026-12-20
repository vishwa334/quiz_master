package com.project.quizmasterbackend.it;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V20 (API security layer qm-sec/1 storage) on a scratch schema "it_mig20": built up to V19 with a user, then migrated. Checks that the tables of
 * spec 9.8, 10.3, 11.2 and 15 exist with the rules the protocol relies on (state machine values, one ACTIVE and one PENDING key per device and type,
 * a normal logged nonce table that refuses a second insert, idempotency states, no column that could hold a private key) and that nothing that
 * existed changes. Never touches "public" or "it_test".
 */
@Tag("integration")
class ApiSecurityMigrationTest {

    static final String SCHEMA = "it_mig20";

    DriverManagerDataSource ds;
    JdbcTemplate jdbc;

    @BeforeEach
    void freshSchema() {
        String base = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/quizmaster");
        ds = new DriverManagerDataSource(base + "?currentSchema=" + SCHEMA, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        flyway("19").clean();
        flyway("19").migrate();
    }

    @AfterEach
    void dropSchema() {
        flyway(null).clean();
    }

    Flyway flyway(String target) {
        var c = Flyway.configure().dataSource(ds).schemas(SCHEMA).locations("classpath:db/migration/postgresql").cleanDisabled(false);
        if (target != null) c.target(target);
        return c.load();
    }

    long user(String name) {
        return jdbc.queryForObject("insert into users (username, password) values (?, 'x') returning user_id", Long.class, name);
    }

    UUID device(long userId) {
        return jdbc.queryForObject("insert into client_devices (user_id, label) values (?, 'Chrome on Windows') returning id", UUID.class, userId);
    }

    int key(long userId, UUID device, int set, String id, String type, String status) {
        String alg = type.equals("SIG") ? "PS256" : "RSA-OAEP-256";
        String activated = status.equals("PENDING") || status.equals("REVOKED") ? "null" : "now()";
        String revoked = status.equals("REVOKED") ? "now(), 'USER'" : "null, null";
        return jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status, activated_at, expires_at, revoked_at, revoked_by) "
                + "values (?, ?, ?, ?, ?, '\\x01'::bytea, ?, 3072, ?, " + activated + ", now() + interval '90 days', " + revoked + ")", userId, device, set, id, type, alg, status);
    }

    @Test
    void migratesFromV19WithoutTouchingExistingDataAndCreatesTheSpecTables() {
        long u = user("mig20-before");
        int usersBefore = jdbc.queryForObject("select count(*) from users", Integer.class);
        flyway(null).migrate();
        assertThat(jdbc.queryForObject("select max(version::int) from flyway_schema_history where success", Integer.class)).isGreaterThanOrEqualTo(20);
        assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isEqualTo(usersBefore);
        assertThat(jdbc.queryForObject("select username from users where user_id = ?", String.class, u)).isEqualTo("mig20-before");
        List<String> tables = jdbc.queryForList("select table_name from information_schema.tables where table_schema = ? and table_name in ('client_devices','client_public_keys',"
                + "'security_challenges','security_activation','security_download_tickets','security_audit_log','api_nonces','api_idempotency')", String.class, SCHEMA);
        assertThat(tables).containsExactlyInAnyOrder("client_devices", "client_public_keys", "security_challenges", "security_activation", "security_download_tickets",
                "security_audit_log", "api_nonces", "api_idempotency");
        for (String t : tables) assertThat(jdbc.queryForObject("select count(*) from " + t, Integer.class)).as(t + " starts empty").isZero();
    }

    @Test
    void noColumnCanHoldAPrivateKey() {
        flyway(null).migrate();
        assertThat(jdbc.queryForList("select table_name || '.' || column_name from information_schema.columns where table_schema = ? and "
                + "(column_name ilike '%private%' or column_name ilike '%secret%' or column_name ilike '%password%' or column_name ilike '%pkcs8%') "
                + "and table_name in ('client_devices','client_public_keys','security_challenges','security_download_tickets','security_audit_log','api_nonces','api_idempotency')",
                String.class, SCHEMA)).isEmpty();
        // the activation proof keeps only a hash of the secret
        assertThat(jdbc.queryForList("select column_name from information_schema.columns where table_schema = ? and table_name = 'security_activation'", String.class, SCHEMA))
                .contains("secret_hash").doesNotContain("secret");
    }

    @Test
    void theNonceTableIsAnOrdinaryLoggedTableAndTheSecondInsertOfTheSameHashIsNotFirstUse() {
        flyway(null).migrate();
        assertThat(jdbc.queryForObject("select c.relpersistence from pg_class c join pg_namespace n on n.oid = c.relnamespace where n.nspname = ? and c.relname = 'api_nonces'", String.class, SCHEMA))
                .as("decision Q6 A: not UNLOGGED").isEqualTo("p");
        String sql = "insert into api_nonces (nonce_hash, key_id, expires_at) values (decode('aa', 'hex'), 'dev-sig-x', now() + interval '5 minutes') on conflict (nonce_hash) do nothing";
        assertThat(jdbc.update(sql)).as("first use").isEqualTo(1);
        assertThat(jdbc.update(sql)).as("replay").isZero();
        assertThat(jdbc.queryForObject("select count(*) from pg_indexes where schemaname = ? and tablename = 'api_nonces' and indexdef like '%(expires_at)%'", Integer.class, SCHEMA)).isEqualTo(1);
    }

    @Test
    void aDeviceHasKeySetsInTheStatesOfTheStateMachineOnly() {
        flyway(null).migrate();
        long u = user("mig20-keys");
        UUID d = device(u);
        for (String status : List.of("PENDING", "ACTIVE", "RETIRING", "EXPIRED", "REVOKED")) {
            UUID dev = device(u);
            assertThat(key(u, dev, 1, "dev-sig-ok-" + status, "SIG", status)).isEqualTo(1);
        }
        assertThatThrownBy(() -> jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status) "
                + "values (?, ?, 1, 'dev-sig-bad1', 'SIG', '\\x01'::bytea, 'PS256', 3072, 'ACTIVATING')", u, d)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status, revoked_at, revoked_by) "
                + "values (?, ?, 1, 'dev-sig-bad2', 'SIG', '\\x01'::bytea, 'PS256', 3072, 'REVOKED', now(), 'SOMEONE')", u, d)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status) "
                + "values (?, ?, 1, 'dev-sig-bad3', 'SIG', '\\x01'::bytea, 'PS256', 3072, 'REVOKED')", u, d)).as("REVOKED needs revoked_at and revoked_by").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status) "
                + "values (?, ?, 1, 'dev-sig-bad4', 'SIG', '\\x01'::bytea, 'PS256', 3072, 'ACTIVE')", u, d)).as("ACTIVE needs activated_at").isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void onlyThreeThousandAndSeventyTwoBitKeysAndTheRightAlgorithmPerTypeAreStored() {
        flyway(null).migrate();
        long u = user("mig20-bits");
        UUID d = device(u);
        assertThatThrownBy(() -> jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status) "
                + "values (?, ?, 1, 'dev-sig-2048', 'SIG', '\\x01'::bytea, 'PS256', 2048, 'PENDING')", u, d)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status) "
                + "values (?, ?, 1, 'dev-sig-alg', 'SIG', '\\x01'::bytea, 'RSA-OAEP-256', 3072, 'PENDING')", u, d)).as("a SIG key is PS256 only").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status) "
                + "values (?, ?, 1, 'dev-enc-alg', 'ENC', '\\x01'::bytea, 'PS256', 3072, 'PENDING')", u, d)).as("an ENC key is RSA-OAEP-256 only").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status) "
                + "values (?, ?, 1, 'bad id with spaces', 'SIG', '\\x01'::bytea, 'PS256', 3072, 'PENDING')", u, d)).as("key id format").isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aRotationMayHaveOneActiveAndOnePendingKeySetButNotTwoOfTheSameState() {
        flyway(null).migrate();
        long u = user("mig20-rotate");
        UUID d = device(u);
        key(u, d, 1, "dev-sig-set1", "SIG", "ACTIVE");
        key(u, d, 1, "dev-enc-set1", "ENC", "ACTIVE");
        // the rotation registers the next set as PENDING while the current one is ACTIVE
        assertThat(key(u, d, 2, "dev-sig-set2", "SIG", "PENDING")).isEqualTo(1);
        assertThat(key(u, d, 2, "dev-enc-set2", "ENC", "PENDING")).isEqualTo(1);
        assertThatThrownBy(() -> key(u, d, 3, "dev-sig-set3", "SIG", "PENDING")).as("one PENDING SIG key per device").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> key(u, d, 3, "dev-sig-set3b", "SIG", "ACTIVE")).as("one ACTIVE SIG key per device").isInstanceOf(DataIntegrityViolationException.class);
        // activation: the old set retires, the new set becomes active, in one transaction
        jdbc.update("update client_public_keys set status = 'RETIRING' where device_id = ? and key_set_no = 1", d);
        jdbc.update("update client_public_keys set status = 'ACTIVE', activated_at = now() where device_id = ? and key_set_no = 2", d);
        assertThat(jdbc.queryForObject("select count(*) from client_public_keys where device_id = ? and status = 'ACTIVE'", Integer.class, d)).isEqualTo(2);
        // a key id is unique across the platform, and one key per (device, set, type)
        assertThatThrownBy(() -> key(u, device(u), 1, "dev-sig-set1", "SIG", "PENDING")).as("key id unique").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> key(u, d, 2, "dev-sig-dup", "SIG", "EXPIRED")).as("one SIG key per (device, set)").isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void challengesActivationsAndTicketsKeepTheirRules() {
        flyway(null).migrate();
        long u = user("mig20-flow");
        UUID d = device(u);
        UUID challenge = UUID.randomUUID();
        assertThat(jdbc.update("insert into security_challenges (id, user_id, purpose, challenge_hash, expires_at) values (?, ?, 'REGISTER', decode('00', 'hex'), now() + interval '300 seconds')", challenge, u)).isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update("insert into security_challenges (id, user_id, purpose, challenge_hash, expires_at) values (?, ?, 'LOGIN', decode('00', 'hex'), now())", UUID.randomUUID(), u))
                .isInstanceOf(DataIntegrityViolationException.class);
        // the single-use consume statement of spec 9.2
        String consume = "update security_challenges set used_at = now() where id = ? and user_id = ? and purpose = 'REGISTER' and used_at is null and expires_at > now()";
        assertThat(jdbc.update(consume, challenge, u)).as("first consume").isEqualTo(1);
        assertThat(jdbc.update(consume, challenge, u)).as("second consume").isZero();

        assertThat(jdbc.update("insert into security_activation (device_id, key_set_no, secret_hash, tries, expires_at) values (?, 1, decode('00', 'hex'), 0, now() + interval '300 seconds')", d)).isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update("update security_activation set tries = 4 where device_id = ?", d)).isInstanceOf(DataIntegrityViolationException.class);

        long imp = jdbc.queryForObject("insert into organisation (type, name, slug, status) values ('COLLEGE', 'c', 'c-mig20', 'ACTIVE') returning id", Long.class);
        long importId = jdbc.queryForObject("insert into member_import (organisation_id, created_by, status, total_rows, valid_rows, existing_user_rows, error_rows, expires_at) "
                + "values (?, ?, 'PREVIEWED', 0, 0, 0, 0, now() + interval '1 day') returning id", Long.class, imp, u);
        jdbc.update("insert into security_download_tickets (ticket_hash, user_id, import_id, expires_at) values (decode('01', 'hex'), ?, ?, now() + interval '60 seconds')", u, importId);
        String useTicket = "update security_download_tickets set used_at = now() where ticket_hash = decode('01', 'hex') and user_id = ? and import_id = ? and used_at is null and expires_at > now()";
        assertThat(jdbc.update(useTicket, u, importId)).isEqualTo(1);
        assertThat(jdbc.update(useTicket, u, importId)).as("a ticket works once").isZero();
    }

    @Test
    void idempotencyRecordsFollowTheStateMachineAndTheSizeCap() {
        flyway(null).migrate();
        long u = user("mig20-idem");
        UUID key = UUID.randomUUID();
        String insert = "insert into api_idempotency (user_id, idem_key, method, path, query, body_sha256, state, expires_at) values (?, ?, 'POST', '/api/attempts/1/submit', '-', decode('00', 'hex'), 'IN_PROGRESS', now() + interval '24 hours') on conflict do nothing";
        assertThat(jdbc.update(insert, u, key)).as("new key wins").isEqualTo(1);
        assertThat(jdbc.update(insert, u, key)).as("same user and key does not insert again").isZero();
        assertThat(jdbc.update(insert, user("mig20-idem-2"), key)).as("another person's key value is independent").isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update("update api_idempotency set state = 'DONE' where user_id = ?", u)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update api_idempotency set state = 'COMPLETED' where user_id = ? and idem_key = ?", u, key)).as("COMPLETED needs a status").isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.update("update api_idempotency set state = 'COMPLETED', response_status = 200, response_content_type = 'application/json', response_body = decode('7b7d', 'hex') where user_id = ? and idem_key = ?", u, key)).isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update("update api_idempotency set response_body = decode(repeat('00', 65537), 'hex') where user_id = ? and idem_key = ?", u, key)).as("a stored body is at most 64 KiB").isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.update("update api_idempotency set response_body = decode(repeat('00', 65536), 'hex') where user_id = ? and idem_key = ?", u, key)).isEqualTo(1);
        // the take-over of a crashed holder (spec 11.2)
        UUID stuck = UUID.randomUUID();
        jdbc.update(insert, u, stuck);
        jdbc.update("update api_idempotency set created_at = now() - interval '61 seconds' where user_id = ? and idem_key = ?", u, stuck);
        assertThat(jdbc.update("update api_idempotency set created_at = now() where user_id = ? and idem_key = ? and state = 'IN_PROGRESS' and created_at < now() - interval '60 seconds'", u, stuck)).isEqualTo(1);
    }

    @Test
    void theSecurityAuditLogTakesFactsAndKeepsThemWhenTheirSubjectsAreGone() {
        flyway(null).migrate();
        assertThat(jdbc.update("insert into security_audit_log (event, actor_user_id, user_id, device_id, sig_key_id, enc_key_id, from_state, to_state, reason, canonical_sha256, ckid, detail) "
                + "values ('KEYSET_ACTIVATED', 1, 2, ?, 'dev-sig-a', 'dev-enc-a', 'PENDING', 'ACTIVE', 'ACTIVATED', 'wuTg7rrs-7KJrpb3Fve5o1yaY2YsbihzWYJVs-Pz2yM', 'dev-sig-a', 'x')", UUID.randomUUID())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from information_schema.table_constraints where table_schema = ? and table_name = 'security_audit_log' and constraint_type = 'FOREIGN KEY'", Integer.class, SCHEMA))
                .as("no foreign keys: the log outlives what it describes").isZero();
    }
}
