package com.project.quizmasterbackend.it;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V15 (email and notifications) on a scratch schema "it_mig15": built up to V14 with accounts in it, then migrated. Checks that
 * existing accounts count as verified, the platform settings are seeded with today's behaviour, and the database itself refuses
 * what the rules forbid (a critical category preference, a second use of one token hash, a bad contact status). Never touches
 * "public" or "it_test".
 */
@Tag("integration")
class EmailNotificationsMigrationTest {

    static final String SCHEMA = "it_mig15";

    DriverManagerDataSource ds;
    JdbcTemplate jdbc;

    @BeforeEach
    void freshSchema() {
        String base = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/quizmaster");
        ds = new DriverManagerDataSource(base + "?currentSchema=" + SCHEMA, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        flyway("14").clean();
        flyway("14").migrate();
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

    @Test
    void existingAccountsCountAsVerifiedAndNewOnesStartUnverified() {
        long old = user("mig15-old");
        flyway(null).migrate();
        assertThat(jdbc.queryForObject("select email_verified_at is not null from users where user_id = ?", Boolean.class, old)).isTrue();
        long fresh = user("mig15-new");
        assertThat(jdbc.queryForObject("select email_verified_at is null from users where user_id = ?", Boolean.class, fresh)).isTrue();
    }

    @Test
    void platformSettingsAreSeededWithTheCurrentBehaviour() {
        flyway(null).migrate();
        assertThat(jdbc.queryForObject("select setting_value from platform_setting where setting_key = 'requireVerifiedEmailToAttempt'", String.class)).isEqualTo("false");
        assertThat(jdbc.queryForObject("select setting_value from platform_setting where setting_key = 'examReminderOffsets'", String.class)).isEqualTo("PT24H,PT1H");
        assertThat(jdbc.queryForObject("select setting_value from platform_setting where setting_key = 'contactFormEnabled'", String.class)).isEqualTo("true");
        assertThat(jdbc.queryForObject("select count(*) from platform_setting", Integer.class)).isEqualTo(3);
    }

    @Test
    void theDatabaseRefusesWhatTheRulesForbid() {
        flyway(null).migrate();
        long u = user("mig15-rules");
        // only the non-critical categories can be switched off
        jdbc.update("insert into notification_preference (user_id, category, enabled) values (?, 'EXAM_REMINDER', false)", u);
        assertThatThrownBy(() -> jdbc.update("insert into notification_preference (user_id, category, enabled) values (?, 'PASSWORD_RESET', false)", u))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update("insert into notification_preference (user_id, category, enabled) values (?, 'EXAM_REMINDER', true)", u))
                .as("one row per user and category").isInstanceOf(Exception.class);

        // a token hash is unique and the purpose is one of the two
        String hash = "a".repeat(64);
        String insert = "insert into auth_token (user_id, purpose, token_hash, expires_at) values (?, ?, ?, now() + interval '1 hour')";
        jdbc.update(insert, u, "PASSWORD_RESET", hash);
        assertThatThrownBy(() -> jdbc.update(insert, u, "EMAIL_VERIFY", hash)).as("duplicate hash").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update(insert, u, "SOMETHING_ELSE", "b".repeat(64))).as("bad purpose").isInstanceOf(Exception.class);

        // the contact form: a known status only
        jdbc.update("insert into contact_message (name, email, subject, message) values ('A', 'a@example.test', 's', 'm')");
        assertThat(jdbc.queryForObject("select status from contact_message", String.class)).isEqualTo("NEW");
        assertThatThrownBy(() -> jdbc.update("update contact_message set status = 'DELETED'")).isInstanceOf(Exception.class);

        // the outbox accepts the new final state and still refuses an unknown one
        jdbc.update("insert into email_outbox (template, to_address, subject, body_html, body_text, status) "
                + "values ('t', 'x@example.test', 's', 'h', 't', 'SKIPPED_PREFERENCE')");
        assertThatThrownBy(() -> jdbc.update("update email_outbox set status = 'LOST'")).isInstanceOf(Exception.class);

        // an attachment is a result card or a certificate, and goes with its email
        long mail = jdbc.queryForObject("select id from email_outbox limit 1", Long.class);
        assertThatThrownBy(() -> jdbc.update("insert into email_attachment (outbox_id, filename, kind, ref_id) values (?, 'f.pdf', 'PHOTO', 1)", mail))
                .isInstanceOf(Exception.class);
        jdbc.update("insert into email_attachment (outbox_id, filename, kind, ref_id) values (?, 'f.pdf', 'RESULT_CARD', 1)", mail);
        jdbc.update("delete from email_outbox where id = ?", mail);
        assertThat(jdbc.queryForObject("select count(*) from email_attachment", Integer.class)).isZero();
    }
}
