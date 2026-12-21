package com.project.quizmasterbackend.it;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V12 (public quizzes) on a scratch schema "it_mig12": built up to V11, filled with old-shape rows, then migrated. Checks
 * the public link backfill and the attempted_at backfill (including text that cannot be read). Never touches "public" or "it_test".
 */
@Tag("integration")
class PublicQuizMigrationTest {

    static final String SCHEMA = "it_mig12";

    DriverManagerDataSource ds;
    JdbcTemplate jdbc;

    @BeforeEach
    void freshSchema() {
        String base = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/quizmaster");
        ds = new DriverManagerDataSource(base + "?currentSchema=" + SCHEMA, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        flyway("11").clean();
        flyway("11").migrate();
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

    long quiz(String slug, String status, String visibility) {
        long platform = jdbc.queryForObject("select id from organisation where type = 'PLATFORM'", Long.class);
        return jdbc.queryForObject("insert into quizzes (title, description, is_active, owner_organisation_id, slug, status, visibility) "
                + "values (?, 'd', ?, ?, ?, ?, ?) returning quiz_id", Long.class, slug, "PUBLISHED".equals(status), platform, slug, status, visibility);
    }

    long result(long userId, long quizId, String text) {
        return jdbc.queryForObject("insert into quiz_results (user_id, total_obtained_marks, attempt_datetime, quiz_quiz_id) values (?, 5, ?, ?) returning quiz_res_id",
                Long.class, userId, text, quizId);
    }

    @Test
    void publicQuizzesGetUniqueLinksAndAttemptsGetRealTimestamps() {
        long q1 = quiz("algebra-basics", "PUBLISHED", "PUBLIC");
        long draft = quiz("draft-public", "DRAFT", "PUBLIC");
        long members = quiz("members-only", "PUBLISHED", "PLATFORM_MEMBERS");
        long userId = jdbc.queryForObject("insert into users (username, password) values ('legacy', 'x') returning user_id", Long.class);
        long ist = result(userId, q1, "2026-12-18 10:30:00");        // how the application wrote it: Asia/Kolkata
        long dateOnly = result(userId, q1, "2026-12-01");
        long iso = result(userId, q1, "2026-12-18T10:30:00Z");       // carries its own zone
        long impossible = result(userId, q1, "2026-13-45 99:99:99"); // looks right, is not a date
        long garbage = result(userId, q1, "yesterday");
        long empty = result(userId, q1, "");

        flyway(null).migrate();

        // public links: only PUBLIC + PUBLISHED quizzes, unique
        assertThat(jdbc.queryForObject("select public_slug from quizzes where quiz_id = ?", String.class, q1)).isEqualTo("algebra-basics");
        assertThat(jdbc.queryForObject("select public_slug from quizzes where quiz_id = ?", String.class, draft)).isNull();
        assertThat(jdbc.queryForObject("select public_slug from quizzes where quiz_id = ?", String.class, members)).isNull();
        assertThat(jdbc.queryForObject("select featured_rank from quizzes where quiz_id = ?", Integer.class, q1)).isNull();

        // attempt timestamps
        assertThat(jdbc.queryForObject("select attempted_at at time zone 'UTC' from quiz_results where quiz_res_id = ?", java.sql.Timestamp.class, ist).toString())
                .startsWith("2026-12-18 05:00:00");
        assertThat(jdbc.queryForObject("select attempted_at at time zone 'UTC' from quiz_results where quiz_res_id = ?", java.sql.Timestamp.class, dateOnly).toString())
                .startsWith("2026-11-30 18:30:00");
        assertThat(jdbc.queryForObject("select attempted_at at time zone 'UTC' from quiz_results where quiz_res_id = ?", java.sql.Timestamp.class, iso).toString())
                .startsWith("2026-12-18 10:30:00");
        for (long id : List.of(impossible, garbage, empty)) {
            assertThat(jdbc.queryForObject("select attempted_at from quiz_results where quiz_res_id = ?", java.sql.Timestamp.class, id)).as("row %d", id).isNull();
        }
        assertThat(jdbc.queryForObject("select count(*) from quiz_results", Integer.class)).isEqualTo(6); // nothing lost

        // new rows written without the column get the default
        long fresh = result(userId, q1, "2026-12-18 11:00:00");
        assertThat(jdbc.queryForObject("select attempted_at is not null from quiz_results where quiz_res_id = ?", Boolean.class, fresh)).isTrue();
    }

    @Test
    void twoPublicQuizzesWithTheSameSlugBothGetALinkAndTheTableRulesHold() {
        long platform = jdbc.queryForObject("select id from organisation where type = 'PLATFORM'", Long.class);
        long college = jdbc.queryForObject("insert into organisation (type, name, slug, status) values ('COLLEGE', 'C', 'college-c', 'ACTIVE') returning id", Long.class);
        long a = quiz("same-name", "PUBLISHED", "PUBLIC");
        long b = jdbc.queryForObject("insert into quizzes (title, description, is_active, owner_organisation_id, slug, status, visibility) "
                + "values ('same-name', 'd', true, ?, 'same-name', 'PUBLISHED', 'PUBLIC') returning quiz_id", Long.class, college);

        flyway(null).migrate();

        String first = jdbc.queryForObject("select public_slug from quizzes where quiz_id = ?", String.class, a);
        String second = jdbc.queryForObject("select public_slug from quizzes where quiz_id = ?", String.class, b);
        assertThat(first).isEqualTo("same-name");
        assertThat(second).isEqualTo("same-name-" + b).isNotEqualTo(first);
        assertThat(platform).isNotEqualTo(college);

        // uniqueness is enforced by the database, history is keyed by the old slug, rank is 1-12
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () -> jdbc.update("update quizzes set public_slug = 'same-name' where quiz_id = ?", b));
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () -> jdbc.update("update quizzes set featured_rank = 13 where quiz_id = ?", a));
        jdbc.update("insert into quiz_slug_history (old_slug, quiz_id) values ('old-name', ?)", a);
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () -> jdbc.update("insert into quiz_slug_history (old_slug, quiz_id) values ('old-name', ?)", b));
    }
}
