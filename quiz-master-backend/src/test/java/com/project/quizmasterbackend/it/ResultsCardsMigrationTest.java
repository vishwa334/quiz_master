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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V14 (results, report cards, certificates) on a scratch schema "it_mig14": built up to V13, filled with attempts in every state,
 * then migrated. Checks that only published attempts get a code, a percentage and a grade from the platform default scale, that
 * the codes are unique and well formed, and that the database refuses a second active certificate or a bad grade scale.
 * Never touches "public" or "it_test".
 */
@Tag("integration")
class ResultsCardsMigrationTest {

    static final String SCHEMA = "it_mig14";

    DriverManagerDataSource ds;
    JdbcTemplate jdbc;

    @BeforeEach
    void freshSchema() {
        String base = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/quizmaster");
        ds = new DriverManagerDataSource(base + "?currentSchema=" + SCHEMA, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        flyway("13").clean();
        flyway("13").migrate();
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

    long platform() {
        return jdbc.queryForObject("select id from organisation where type = 'PLATFORM'", Long.class);
    }

    long quiz(String slug) {
        return jdbc.queryForObject("insert into quizzes (title, description, is_active, owner_organisation_id, slug, status, visibility) "
                + "values (?, 'd', true, ?, ?, 'PUBLISHED', 'PLATFORM_MEMBERS') returning quiz_id", Long.class, slug, platform(), slug);
    }

    long user(String name) {
        return jdbc.queryForObject("insert into users (username, password) values (?, 'x') returning user_id", Long.class, name);
    }

    long attempt(long quizId, long userId, int no, String status, String score, String max) {
        String published = status.equals("PUBLISHED") ? "now()" : "null";
        String submitted = status.equals("IN_PROGRESS") ? "null" : "now()";
        return jdbc.queryForObject("insert into quiz_attempt (quiz_id, user_id, organisation_id, attempt_no, status, started_at, deadline_at, submitted_at, "
                + "published_at, question_snapshot, score, max_score) values (?, ?, ?, ?, ?, now() - interval '1 hour', now() + interval '1 hour', " + submitted + ", "
                + published + ", '[]'::jsonb, ?::numeric, ?::numeric) returning id", Long.class, quizId, userId, platform(), no, status, score, max);
    }

    String str(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    @Test
    void publishedAttemptsGetAFrozenCodePercentageAndGradeAndOthersStayEmpty() {
        long q = quiz("mig14");
        long u = user("mig14-student");
        long a95 = attempt(q, u, 1, "PUBLISHED", "19", "20");        // 95  -> A+
        long a90 = attempt(q, u, 2, "PUBLISHED", "9", "10");         // 90  -> A+
        long a89 = attempt(q, u, 3, "PUBLISHED", "8.9", "10");       // 89  -> A
        long a33 = attempt(q, u, 4, "PUBLISHED", "1", "3");          // 33.33 -> F
        long a50 = attempt(q, u, 5, "PUBLISHED", "5", "10");         // 50  -> D
        long over = attempt(q, u, 6, "PUBLISHED", "12", "10");       // above max -> clamped to 100
        long zero = attempt(q, u, 7, "PUBLISHED", "0", "0");         // a quiz without marks: no grade
        long evaluated = attempt(q, u, 8, "EVALUATED", "5", "10");
        long submitted = attempt(q, u, 9, "SUBMITTED", null, "10");

        flyway(null).migrate();

        assertThat(str("select grade from quiz_attempt where id = ?", a95)).isEqualTo("A+");
        assertThat(str("select grade from quiz_attempt where id = ?", a90)).isEqualTo("A+");
        assertThat(str("select grade from quiz_attempt where id = ?", a89)).isEqualTo("A");
        assertThat(str("select grade from quiz_attempt where id = ?", a33)).isEqualTo("F");
        assertThat(str("select grade from quiz_attempt where id = ?", a50)).isEqualTo("D");
        assertThat(str("select grade from quiz_attempt where id = ?", over)).isEqualTo("A+");
        assertThat(str("select percentage::text from quiz_attempt where id = ?", a95)).isEqualTo("95.00");
        assertThat(str("select percentage::text from quiz_attempt where id = ?", a33)).isEqualTo("33.33");
        assertThat(str("select percentage::text from quiz_attempt where id = ?", over)).isEqualTo("100.00");
        assertThat(str("select percentage::text from quiz_attempt where id = ?", zero)).isEqualTo("0.00");
        assertThat(str("select grade from quiz_attempt where id = ?", zero)).isNull();

        // codes only on published attempts: well formed and unique
        List<String> codes = jdbc.queryForList("select verification_code from quiz_attempt where status = 'PUBLISHED'", String.class);
        assertThat(codes).hasSize(7).doesNotContainNull().doesNotHaveDuplicates();
        assertThat(codes).allMatch(c -> c.matches("QM-[2-9A-HJKMNP-TV-Z]{4}-[2-9A-HJKMNP-TV-Z]{4}"));
        for (long id : new long[]{evaluated, submitted}) {
            assertThat(str("select verification_code from quiz_attempt where id = ?", id)).isNull();
            assertThat(str("select grade from quiz_attempt where id = ?", id)).isNull();
            assertThat(str("select percentage::text from quiz_attempt where id = ?", id)).isNull();
        }
        // the database itself keeps codes unique
        assertThatThrownBy(() -> jdbc.update("update quiz_attempt set verification_code = ? where id = ?", codes.get(0), evaluated)).isInstanceOf(Exception.class);
    }

    @Test
    void theDefaultGradeScaleIsSeededOnceAndTheDatabaseRefusesABadOne() {
        flyway(null).migrate();
        assertThat(jdbc.queryForObject("select count(*) from grade_scale where organisation_id is null", Integer.class)).isEqualTo(1);
        assertThat(str("select bands::text from grade_scale where organisation_id is null")).contains("A+").contains("\"F\"").contains("90");
        // a second platform default is refused
        assertThatThrownBy(() -> jdbc.update("insert into grade_scale (bands) values ('[{\"grade\":\"P\",\"minPercent\":0}]'::jsonb)")).isInstanceOf(Exception.class);
        // an empty or oversized scale is refused
        long org = platform();
        assertThatThrownBy(() -> jdbc.update("insert into grade_scale (organisation_id, bands) values (?, '[]'::jsonb)", org)).isInstanceOf(Exception.class);
        StringBuilder many = new StringBuilder("[");
        for (int i = 0; i < 13; i++) many.append(i > 0 ? "," : "").append("{\"grade\":\"G").append(i).append("\",\"minPercent\":").append(i).append("}");
        many.append("]");
        assertThatThrownBy(() -> jdbc.update("insert into grade_scale (organisation_id, bands) values (?, ?::jsonb)", org, many.toString())).isInstanceOf(Exception.class);
        // one scale per organisation
        jdbc.update("insert into grade_scale (organisation_id, bands) values (?, '[{\"grade\":\"P\",\"minPercent\":0}]'::jsonb)", org);
        assertThatThrownBy(() -> jdbc.update("insert into grade_scale (organisation_id, bands) values (?, '[{\"grade\":\"Q\",\"minPercent\":0}]'::jsonb)", org)).isInstanceOf(Exception.class);
    }

    @Test
    void quizSettingsDefaultToTheCurrentBehaviourAndCertificatesAreOneActivePerAttempt() {
        long q = quiz("mig14-defaults");
        long u = user("mig14-cert");
        long a = attempt(q, u, 1, "PUBLISHED", "9", "10");
        flyway(null).migrate();
        assertThat(jdbc.queryForObject("select show_grades from quizzes where quiz_id = ?", Boolean.class, q)).isTrue();
        assertThat(str("select review_mode from quizzes where quiz_id = ?", q)).isEqualTo("FULL");
        assertThatThrownBy(() -> jdbc.update("update quizzes set review_mode = 'EVERYTHING' where quiz_id = ?", q)).isInstanceOf(Exception.class);
        assertThat(str("select column_default from information_schema.columns where table_schema = ? and table_name = 'media_asset' and column_name = 'purpose'", SCHEMA))
                .contains("LIBRARY");

        long org = platform();
        String insert = "insert into certificate (attempt_id, user_id, organisation_id, verification_code, issued_by, issued_at, status) values (?, ?, ?, ?, ?, now(), 'ISSUED')";
        jdbc.update(insert, a, u, org, "QC-AAAA-BBBB", u);
        assertThatThrownBy(() -> jdbc.update(insert, a, u, org, "QC-CCCC-DDDD", u)).as("second active certificate").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update(insert, a, u, org, "QC-AAAA-BBBB", u)).as("duplicate code").isInstanceOf(Exception.class);
        // revoked needs who, when and why; then a new one can be issued
        assertThatThrownBy(() -> jdbc.update("update certificate set status = 'REVOKED' where attempt_id = ?", a)).as("revoked without details").isInstanceOf(Exception.class);
        jdbc.update("update certificate set status = 'REVOKED', revoked_by = ?, revoked_at = now(), revoke_reason = 'test' where attempt_id = ?", u, a);
        jdbc.update(insert, a, u, org, "QC-CCCC-DDDD", u);
        assertThat(jdbc.queryForObject("select count(*) from certificate where attempt_id = ?", Integer.class, a)).isEqualTo(2);
    }
}
