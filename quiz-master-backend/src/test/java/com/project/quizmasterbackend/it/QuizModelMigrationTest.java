package com.project.quizmasterbackend.it;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V10 (quiz model) on a scratch schema "it_mig": the schema is built up to V9, filled with old-shape rows (the way the dev
 * database looks), then migrated to V10. Nothing here touches the "public" or "it_test" schemas.
 */
@Tag("integration")
class QuizModelMigrationTest {

    static final String SCHEMA = "it_mig";

    DriverManagerDataSource ds;
    JdbcTemplate jdbc;

    @BeforeEach
    void freshSchema() {
        String base = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/quizmaster");
        ds = new DriverManagerDataSource(base + "?currentSchema=" + SCHEMA, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        flyway("9").clean();
        flyway("9").migrate();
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

    void migrateToLatest() {
        flyway(null).migrate();
    }

    long category(String title) {
        return jdbc.queryForObject("insert into categories (title, description) values (?, 'd') returning cat_id", Long.class, title);
    }

    long quiz(String title, boolean active, Long cat) {
        return jdbc.queryForObject("insert into quizzes (title, description, is_active, category_cat_id) values (?, 'about', ?, ?) returning quiz_id", Long.class, title, active, cat);
    }

    long question(Long quizId, String content, String o1, String o2, String o3, String o4, String answer) {
        return jdbc.queryForObject("insert into questions (question, option1, option2, option3, option4, answer, quiz_quiz_id) values (?,?,?,?,?,?,?) returning ques_id",
                Long.class, content, o1, o2, o3, o4, answer, quizId);
    }

    @Test
    void emptyDatabaseMigratesAndGetsThePlatformOrganisation() {
        migrateToLatest();
        assertThat(jdbc.queryForObject("select count(*) from organisation where type = 'PLATFORM'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select slug from organisation where type = 'PLATFORM'", String.class)).isEqualTo("quiz-master");
        assertThat(jdbc.queryForObject("select count(*) from quizzes", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from migration_issue", Integer.class)).isZero();
        // a second platform organisation is refused
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () ->
                jdbc.update("insert into organisation (type, name, slug, status) values ('PLATFORM', 'Other', 'other-platform', 'ACTIVE')"));
    }

    @Test
    void oldQuizzesQuestionsAndAnswersMoveIntoTheNewTablesWithNothingLost() {
        long cat1 = category("Java"), cat2 = category("Java"), cat3 = category("!!");
        long q1 = quiz("Java Basics", true, cat1), q2 = quiz("Java Basics", false, cat2), q3 = quiz("??", true, null), q4 = quiz("Empty quiz", true, cat3);
        long a = question(q1, "Which is 2?", "one", "two", "three", "four", "option2");           // the usual "optionN" answer
        long b = question(q1, "Gap in options", "first", null, "", "fourth", "option4");             // empty options leave a gap
        long c = question(q1, "Answer is the text", "Rome", "Paris", null, null, "Paris");           // answer is the option text
        long d = question(q1, "Points at empty option", "x", "y", "", null, "option3");              // unmatched: archived
        long e = question(q2, "Unknown answer", "x", "y", null, null, "zzz");                        // unmatched: archived
        long f = question(q2, "Second quiz", "p", "q", null, null, "option1");
        long orphan = question(null, "No quiz", "m", "n", null, null, "option2");
        long userId = jdbc.queryForObject("insert into users (username, password) values ('legacy', 'x') returning user_id", Long.class);
        jdbc.update("insert into quiz_results (user_id, total_obtained_marks, attempt_datetime, quiz_quiz_id) values (?, 5, '2026-12-01', ?)", userId, q1);

        migrateToLatest();

        // counts preserved: the rows are the same rows
        assertThat(jdbc.queryForObject("select count(*) from quizzes", Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from questions", Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("select count(*) from categories", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from quiz_results where quiz_quiz_id = ?", Integer.class, q1)).isEqualTo(1);

        // quizzes: platform-owned, legacy flag kept in step, unique slugs
        Long platform = jdbc.queryForObject("select id from organisation where type = 'PLATFORM'", Long.class);
        assertThat(jdbc.queryForObject("select count(*) from quizzes where owner_organisation_id = ? and visibility = 'PLATFORM_MEMBERS'", Integer.class, platform)).isEqualTo(4);
        assertThat(jdbc.queryForObject("select status from quizzes where quiz_id = ?", String.class, q1)).isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForObject("select status from quizzes where quiz_id = ?", String.class, q2)).isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("select published_at is not null from quizzes where quiz_id = ?", Boolean.class, q1)).isTrue();
        List<String> slugs = jdbc.queryForList("select slug from quizzes order by quiz_id", String.class);
        assertThat(slugs).doesNotHaveDuplicates().allMatch(s -> s.matches("^[a-z0-9]+(-[a-z0-9]+)*$"));
        assertThat(slugs.get(0)).isEqualTo("java-basics");
        assertThat(slugs.get(2)).startsWith("quiz");
        assertThat(jdbc.queryForObject("select duration_minutes from quizzes where quiz_id = ?", Integer.class, q1)).isEqualTo(8); // 4 questions x 2
        assertThat(jdbc.queryForObject("select duration_minutes from quizzes where quiz_id = ?", Integer.class, q4)).isNull();
        // categories: duplicate titles get different slugs, all top level and active
        List<String> catSlugs = jdbc.queryForList("select slug from categories order by cat_id", String.class);
        assertThat(catSlugs).doesNotHaveDuplicates().hasSize(3);
        assertThat(jdbc.queryForObject("select count(*) from categories where parent_id is null and status = 'ACTIVE'", Integer.class)).isEqualTo(3);

        // questions: owned by the platform, marks default 5, SINGLE_CHOICE
        assertThat(jdbc.queryForObject("select count(*) from questions where owner_organisation_id = ? and type = 'SINGLE_CHOICE' and marks = 5", Integer.class, platform)).isEqualTo(7);

        // options and the correct answer
        assertThat(correct(a)).containsExactly(2);
        assertThat(optionTexts(a)).containsExactly("one", "two", "three", "four");
        assertThat(correct(b)).containsExactly(4);
        assertThat(positions(b)).containsExactly(1, 4);                                   // the gap is kept
        assertThat(correct(c)).containsExactly(2);
        assertThat(correct(f)).containsExactly(1);
        assertThat(correct(orphan)).containsExactly(2);

        // unmatched answers: archived, reported, and their options are kept for review
        assertThat(status(d)).isEqualTo("ARCHIVED");
        assertThat(status(e)).isEqualTo("ARCHIVED");
        assertThat(status(a)).isEqualTo("ACTIVE");
        assertThat(correct(d)).isEmpty();
        assertThat(optionTexts(d)).containsExactly("x", "y");
        List<Map<String, Object>> issues = jdbc.queryForList("select kind, ref_type, ref_id, detail from migration_issue order by ref_id");
        assertThat(issues).hasSize(2);
        assertThat(issues).extracting(m -> m.get("ref_id")).containsExactly(d, e);
        assertThat(issues).allSatisfy(m -> {
            assertThat(m.get("kind")).isEqualTo("QUESTION_ANSWER_UNMATCHED");
            assertThat(m.get("ref_type")).isEqualTo("QUESTION");
        });

        // quiz_question: every question that was in a quiz, in the old order; the orphan stays in the bank only
        assertThat(jdbc.queryForObject("select count(*) from quiz_question", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForList("select question_id from quiz_question where quiz_id = ? order by position", Long.class, q1)).containsExactly(a, b, c, d);
        assertThat(jdbc.queryForList("select position from quiz_question where quiz_id = ? order by position", Integer.class, q2)).containsExactly(1, 2);
        assertThat(jdbc.queryForObject("select count(*) from quiz_question where question_id = ?", Integer.class, orphan)).isZero();
    }

    @Test
    void platformSlugFallsBackWhenTheQuizMasterSlugIsTaken() {
        jdbc.update("insert into organisation (type, name, slug, status) values ('COLLEGE', 'Taken', 'quiz-master', 'ACTIVE')");
        migrateToLatest();
        assertThat(jdbc.queryForObject("select slug from organisation where type = 'PLATFORM'", String.class)).isEqualTo("quiz-master-platform");
    }

    @Test
    void migratingTwiceIsNotNeededButAFurtherRunIsANoOp() {
        quiz("One", true, null);
        migrateToLatest();
        var again = flyway(null).migrate();
        assertThat(again.migrationsExecuted).isZero();
        assertThat(jdbc.queryForObject("select count(*) from organisation where type = 'PLATFORM'", Integer.class)).isEqualTo(1);
    }

    List<Integer> correct(long questionId) {
        return jdbc.queryForList("select position from question_option where question_id = ? and is_correct order by position", Integer.class, questionId);
    }

    List<Integer> positions(long questionId) {
        return jdbc.queryForList("select position from question_option where question_id = ? order by position", Integer.class, questionId);
    }

    List<String> optionTexts(long questionId) {
        return jdbc.queryForList("select text from question_option where question_id = ? order by position", String.class, questionId);
    }

    String status(long questionId) {
        return jdbc.queryForObject("select status from questions where ques_id = ?", String.class, questionId);
    }
}
