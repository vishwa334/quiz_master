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
 * V18 (reports, exports, change of email) on a scratch schema "it_mig18": built up to V17 with an account, a token and a learning revision,
 * then migrated. Checks that what existed is untouched, the new columns start empty, the new token purpose is accepted (a bad one is not),
 * and the database itself refuses a bad export job (format, status, a DONE job without a file). Never touches "public" or "it_test".
 */
@Tag("integration")
class ReportsMigrationTest {

    static final String SCHEMA = "it_mig18";

    DriverManagerDataSource ds;
    JdbcTemplate jdbc;

    @BeforeEach
    void freshSchema() {
        String base = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/quizmaster");
        ds = new DriverManagerDataSource(base + "?currentSchema=" + SCHEMA, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        flyway("17").clean();
        flyway("17").migrate();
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
        return jdbc.queryForObject("insert into users (username, password, email) values (?, 'x', ?) returning user_id", Long.class, name, name + "@example.test");
    }

    long token(long userId, String purpose, String hash) {
        return jdbc.queryForObject("insert into auth_token (user_id, purpose, token_hash, expires_at) values (?, ?, ?, now() + interval '1 day') returning id",
                Long.class, userId, purpose, hash);
    }

    long exportJob(long userId, String format, String status, String storageKey, boolean expires) {
        return jdbc.queryForObject("insert into export_job (user_id, report_key, scope, format, status, storage_key, expires_at) "
                + "values (?, 'results', '{}'::jsonb, ?, ?, ?, " + (expires ? "now() + interval '7 days'" : "null") + ") returning id",
                Long.class, userId, format, status, storageKey);
    }

    @Test
    void whatExistedSurvivesAndTheNewColumnsStartEmpty() {
        long u = user("old-user");
        long t = token(u, "EMAIL_VERIFY", "a".repeat(64));
        long platform = jdbc.queryForObject("select id from organisation where type = 'PLATFORM'", Long.class);
        long item = jdbc.queryForObject("insert into learning_item (kind, owner_type, organisation_id, author_user_id, title, slug, visibility, status, published_at) "
                + "values ('BLOG', 'PLATFORM', ?, ?, 'T', 'old-slug', 'PUBLIC', 'PUBLISHED', now()) returning id", Long.class, platform, u);
        long rev = jdbc.queryForObject("insert into learning_item_revision (item_id, title, submitted_by, status) values (?, 'R', ?, 'PENDING') returning id", Long.class, item, u);

        flyway(null).migrate();

        assertThat(jdbc.queryForObject("select email from users where user_id = ?", String.class, u)).isEqualTo("old-user@example.test");
        assertThat(jdbc.queryForObject("select pending_email from users where user_id = ?", String.class, u)).isNull();
        assertThat(jdbc.queryForObject("select pending_email_at is null from users where user_id = ?", Boolean.class, u)).isTrue();
        assertThat(jdbc.queryForObject("select purpose from auth_token where id = ?", String.class, t)).isEqualTo("EMAIL_VERIFY");
        assertThat(jdbc.queryForObject("select remove_cover from learning_item_revision where id = ?", Boolean.class, rev)).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from export_job", Integer.class)).isZero();
    }

    @Test
    void theNewTokenPurposeIsAcceptedAndABadOneIsNot() {
        flyway(null).migrate();
        long u = user("token-user");
        token(u, "EMAIL_CHANGE", "b".repeat(64));
        token(u, "PASSWORD_RESET", "c".repeat(64));
        assertThatThrownBy(() -> token(u, "SOMETHING_ELSE", "d".repeat(64))).isInstanceOf(Exception.class);
    }

    @Test
    void theDatabaseRefusesABadExportJob() {
        flyway(null).migrate();
        long u = user("export-user");
        long ok = exportJob(u, "CSV", "QUEUED", null, false);
        assertThat(jdbc.queryForObject("select status from export_job where id = ?", String.class, ok)).isEqualTo("QUEUED");
        exportJob(u, "XLSX", "DONE", "file.xlsx", true);
        // closed lists
        assertThatThrownBy(() -> exportJob(u, "DOC", "QUEUED", null, false)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> exportJob(u, "CSV", "WAITING", null, false)).isInstanceOf(Exception.class);
        // a finished job has a file and an expiry date
        assertThatThrownBy(() -> exportJob(u, "PDF", "DONE", null, true)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> exportJob(u, "PDF", "DONE", "file.pdf", false)).isInstanceOf(Exception.class);
        // jobs go with the account
        jdbc.update("delete from export_job where user_id = ?", u);
        assertThat(jdbc.queryForObject("select count(*) from export_job", Integer.class)).isZero();
    }

    @Test
    void theTimeIndexesExist() {
        flyway(null).migrate();
        for (String index : new String[]{"idx_quiz_attempt_started", "idx_users_created", "ix_email_outbox_created", "ix_export_job_user", "ix_export_job_queue", "ix_export_job_expiry"}) {
            assertThat(jdbc.queryForObject("select count(*) from pg_indexes where schemaname = ? and indexname = ?", Integer.class, SCHEMA, index)).as(index).isEqualTo(1);
        }
    }
}
