package com.project.quizmasterbackend.it;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V13 (exam engine) on a scratch schema "it_mig13": built up to V12, filled with old-shape results, then migrated. Checks that
 * every old result becomes one PUBLISHED attempt (numbered per student and quiz), the old table is untouched, and the
 * database refuses a second running attempt. Never touches "public" or "it_test".
 */
@Tag("integration")
class ExamEngineMigrationTest {

    static final String SCHEMA = "it_mig13";

    DriverManagerDataSource ds;
    JdbcTemplate jdbc;

    @BeforeEach
    void freshSchema() {
        String base = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/quizmaster");
        ds = new DriverManagerDataSource(base + "?currentSchema=" + SCHEMA, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        flyway("12").clean();
        flyway("12").migrate();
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

    long quiz(String slug, String passMarks, boolean negative) {
        return jdbc.queryForObject("insert into quizzes (title, description, is_active, owner_organisation_id, slug, status, visibility, pass_marks, negative_marking) "
                + "values (?, 'd', true, ?, ?, 'PUBLISHED', 'PLATFORM_MEMBERS', ?::numeric, ?) returning quiz_id",
                Long.class, slug, platform(), slug, passMarks, negative);
    }

    void question(long quizId, String marks, String override, String status, int position) {
        long id = jdbc.queryForObject("insert into questions (question, answer, option1, option2, owner_organisation_id, type, marks, negative_marks, status) "
                + "values ('Q', 'option1', 'a', 'b', ?, 'SINGLE_CHOICE', ?::numeric, 0, ?) returning ques_id", Long.class, platform(), marks, status);
        jdbc.update("insert into quiz_question (quiz_id, question_id, position, marks_override) values (?, ?, ?, ?::numeric)", quizId, id, position, override);
    }

    long user(String name) {
        return jdbc.queryForObject("insert into users (username, password) values (?, 'x') returning user_id", Long.class, name);
    }

    long result(long userId, long quizId, String marks, String text) {
        return jdbc.queryForObject("insert into quiz_results (user_id, total_obtained_marks, attempt_datetime, quiz_quiz_id) values (?, ?::real, ?, ?) returning quiz_res_id",
                Long.class, userId, marks, text, quizId);
    }

    @Test
    void everyOldResultBecomesAPublishedAttemptAndTheOldTableIsUntouched() {
        long passQuiz = quiz("with-pass-marks", "10", true);
        long openQuiz = quiz("no-pass-marks", null, false);
        long emptyQuiz = quiz("no-questions", "5", false);
        question(passQuiz, "5", null, "ACTIVE", 1);
        question(passQuiz, "5", "8", "ACTIVE", 2);     // the quiz-specific marks count: 5 + 8
        question(passQuiz, "50", null, "ARCHIVED", 3); // archived questions do not count
        question(openQuiz, "4", null, "ACTIVE", 1);
        long u1 = user("legacy-one"), u2 = user("legacy-two");
        long r1 = result(u1, passQuiz, "9.5", "2026-12-18 10:30:00");
        long r2 = result(u1, passQuiz, "10", "2026-12-19 09:00:00");
        long r3 = result(u1, passQuiz, "13", "not a date");
        long r4 = result(u2, passQuiz, "3", "2026-12-18 11:00:00");
        long r5 = result(u1, openQuiz, "4", "2026-12-18 12:00:00");
        long r6 = result(u2, emptyQuiz, "0", "2026-12-18 13:00:00");
        int before = jdbc.queryForObject("select count(*) from quiz_results", Integer.class);
        List<Map<String, Object>> rowsBefore = jdbc.queryForList("select * from quiz_results order by quiz_res_id");

        flyway(null).migrate();

        assertThat(jdbc.queryForObject("select count(*) from quiz_attempt", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("select count(*) from quiz_results", Integer.class)).isEqualTo(before);
        assertThat(jdbc.queryForList("select * from quiz_results order by quiz_res_id")).isEqualTo(rowsBefore);
        assertThat(jdbc.queryForObject("select count(*) from quiz_attempt where status <> 'PUBLISHED' or submit_reason <> 'MANUAL'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from quiz_attempt where organisation_id <> ?", Integer.class, platform())).isZero();

        // numbered per student and quiz in the order of the old ids
        assertThat(no(r1)).isEqualTo(1);
        assertThat(no(r2)).isEqualTo(2);
        assertThat(no(r3)).isEqualTo(3);
        assertThat(no(r4)).isEqualTo(1);
        assertThat(no(r5)).isEqualTo(1);
        assertThat(no(r6)).isEqualTo(1);

        // marks, maximum and pass flag
        assertThat(score(r1)).isEqualByComparingTo("9.5");
        assertThat(max(r1)).isEqualByComparingTo("13");
        assertThat(passed(r1)).isFalse();
        assertThat(passed(r2)).isTrue();
        assertThat(passed(r3)).isTrue();
        assertThat(passed(r4)).isFalse();
        assertThat(passed(r5)).as("no pass marks, no verdict").isNull();
        assertThat(max(r5)).isEqualByComparingTo("4");
        assertThat(max(r6)).as("a quiz without questions").isEqualByComparingTo("0");

        // old results carry no per-question detail
        assertThat(jdbc.queryForObject("select count(*) from quiz_attempt where correct_count is not null or incorrect_count is not null or attempted_count is not null "
                + "or unattempted_count is not null or pending_count is not null", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from attempt_answer", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select jsonb_array_length(question_snapshot -> 'questions') from quiz_attempt where legacy_result_id = ?", Integer.class, r1)).isZero();
        assertThat(jdbc.queryForObject("select count(distinct legacy_result_id) from quiz_attempt", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("select hold_results from quizzes where quiz_id = ?", Boolean.class, passQuiz)).isFalse();
    }

    @Test
    void theDatabaseRefusesASecondRunningAttemptAndADuplicateNumber() {
        long quiz = quiz("constraints", null, false);
        long u = user("constraint-user");
        flyway(null).migrate();
        String insert = "insert into quiz_attempt (quiz_id, user_id, organisation_id, attempt_no, status, started_at, deadline_at, question_snapshot) "
                + "values (?, ?, ?, ?, ?, now(), now() + interval '10 minutes', '{}'::jsonb)";
        jdbc.update(insert, quiz, u, platform(), 1, "IN_PROGRESS");
        assertThatThrownBy(() -> jdbc.update(insert, quiz, u, platform(), 2, "IN_PROGRESS")).hasMessageContaining("ux_quiz_attempt_one_running");
        assertThatThrownBy(() -> jdbc.update(insert, quiz, u, platform(), 1, "IN_PROGRESS")).isInstanceOf(Exception.class);
        // a finished attempt needs a submit time; a running one must not have one
        assertThatThrownBy(() -> jdbc.update(insert, quiz, u, platform(), 3, "SUBMITTED")).hasMessageContaining("ck_quiz_attempt_submitted");
        jdbc.update("update quiz_attempt set status = 'SUBMITTED', submitted_at = now() where quiz_id = ?", quiz);
        jdbc.update(insert, quiz, u, platform(), 2, "IN_PROGRESS");
        assertThat(jdbc.queryForObject("select count(*) from quiz_attempt where quiz_id = ?", Integer.class, quiz)).isEqualTo(2);
    }

    int no(long legacyId) {
        return jdbc.queryForObject("select attempt_no from quiz_attempt where legacy_result_id = ?", Integer.class, legacyId);
    }

    BigDecimal score(long legacyId) {
        return jdbc.queryForObject("select score from quiz_attempt where legacy_result_id = ?", BigDecimal.class, legacyId);
    }

    BigDecimal max(long legacyId) {
        return jdbc.queryForObject("select max_score from quiz_attempt where legacy_result_id = ?", BigDecimal.class, legacyId);
    }

    Boolean passed(long legacyId) {
        return jdbc.queryForObject("select passed from quiz_attempt where legacy_result_id = ?", Boolean.class, legacyId);
    }
}
