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
 * V17 (learning content) on a scratch schema "it_mig17": built up to V16 with a media file and a quiz, then migrated. Checks that
 * what existed is untouched, the two new media purposes are accepted (and a bad one is not), and the database itself refuses what the
 * service must never write: duplicate slugs per kind, public college items outside the rules, a published item without a date, a taken-down
 * item without a reason, two pending revisions of one item. Never touches "public" or "it_test".
 */
@Tag("integration")
class LearningMigrationTest {

    static final String SCHEMA = "it_mig17";

    DriverManagerDataSource ds;
    JdbcTemplate jdbc;

    @BeforeEach
    void freshSchema() {
        String base = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/quizmaster");
        ds = new DriverManagerDataSource(base + "?currentSchema=" + SCHEMA, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        flyway("16").clean();
        flyway("16").migrate();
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

    long user(String name) {
        return jdbc.queryForObject("insert into users (username, password) values (?, 'x') returning user_id", Long.class, name);
    }

    long media(String key, String purpose) {
        return jdbc.queryForObject("insert into media_asset (storage_key, original_name, content_type, size_bytes, purpose, organisation_id) "
                + "values (?, 'a.png', 'image/png', 10, ?, ?) returning id", Long.class, key, purpose, platform());
    }

    long item(String kind, String slug, String owner, String visibility, String status) {
        String published = status.equals("PUBLISHED") ? "now()" : "null";
        return jdbc.queryForObject("insert into learning_item (kind, owner_type, organisation_id, author_user_id, title, slug, visibility, status, published_at, taken_down_reason) "
                + "values (?, ?, ?, ?, 'T', ?, ?, ?, " + published + ", " + (status.equals("TAKEN_DOWN") ? "'why'" : "null") + ") returning id",
                Long.class, kind, owner, platform(), user("u-" + slug + "-" + System.nanoTime()), slug, visibility, status);
    }

    @Test
    void existingMediaSurvivesAndTheNewPurposesAreAccepted() {
        long old = media("old-" + System.nanoTime() + ".png", "LIBRARY");
        flyway(null).migrate();
        assertThat(jdbc.queryForObject("select purpose from media_asset where id = ?", String.class, old)).isEqualTo("LIBRARY");
        media("cover-1.png", "LEARNING_COVER");
        media("thumb-1.png", "LEARNING_THUMB");
        media("logo-1.png", "ORG_LOGO");
        assertThatThrownBy(() -> media("bad-1.png", "SOMETHING_ELSE")).isInstanceOf(Exception.class);
    }

    @Test
    void theDatabaseRefusesWhatTheServiceMustNeverWrite() {
        flyway(null).migrate();
        item("BLOG", "same-slug", "PLATFORM", "PUBLIC", "DRAFT");
        // the same slug is fine in another kind, not in the same kind
        item("TUTORIAL", "same-slug", "PLATFORM", "PUBLIC", "DRAFT");
        assertThatThrownBy(() -> item("BLOG", "same-slug", "PLATFORM", "PUBLIC", "DRAFT")).isInstanceOf(Exception.class);
        // only college content may be shared inside a college
        assertThatThrownBy(() -> item("BLOG", "creator-college", "CREATOR", "COLLEGE", "DRAFT")).isInstanceOf(Exception.class);
        item("BLOG", "college-ok", "COLLEGE", "DEPARTMENT", "DRAFT");
        // a published item has a date, a taken-down item a reason, kinds and statuses are closed lists
        assertThatThrownBy(() -> jdbc.update("update learning_item set status = 'PUBLISHED', published_at = null where slug = 'college-ok'")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update("update learning_item set status = 'TAKEN_DOWN' where slug = 'college-ok'")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> item("VIDEO", "bad-kind", "PLATFORM", "PUBLIC", "DRAFT")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> item("BLOG", "bad-status", "PLATFORM", "PUBLIC", "LIVE")).isInstanceOf(Exception.class);
        item("BLOG", "pub-ok", "PLATFORM", "PUBLIC", "PUBLISHED");
        item("BLOG", "down-ok", "PLATFORM", "PUBLIC", "TAKEN_DOWN");
    }

    @Test
    void oneItemHasAtMostOnePendingRevisionAndSearchUsesTheGeneratedVector() {
        flyway(null).migrate();
        long id = item("BLOG", "rev-item", "PLATFORM", "PUBLIC", "PUBLISHED");
        long user = jdbc.queryForObject("select author_user_id from learning_item where id = ?", Long.class, id);
        String insert = "insert into learning_item_revision (item_id, title, submitted_by, status) values (?, 'R', ?, ?)";
        jdbc.update(insert, id, user, "PENDING");
        assertThatThrownBy(() -> jdbc.update(insert, id, user, "PENDING")).isInstanceOf(Exception.class);
        jdbc.update(insert, id, user, "REJECTED");
        jdbc.update(insert, id, user, "REJECTED"); // history is unlimited

        jdbc.update("update learning_item set title = 'Quadratic equations explained', summary = 'Roots and graphs', body_html = '<p>The <b>discriminant</b> decides</p>', "
                + "tags = '{algebra,maths}' where id = ?", id);
        assertThat(count("select count(*) from learning_item where search_vector @@ websearch_to_tsquery('english', 'quadratic equation')")).isEqualTo(1);
        assertThat(count("select count(*) from learning_item where search_vector @@ websearch_to_tsquery('english', 'discriminant')")).isEqualTo(1);
        assertThat(count("select count(*) from learning_item where search_vector @@ websearch_to_tsquery('english', 'bold')")).isZero();
        assertThat(count("select count(*) from learning_item where tags @> array['algebra']")).isEqualTo(1);
        // the generated column cannot be written by hand
        assertThatThrownBy(() -> jdbc.update("update learning_item set search_vector = to_tsvector('x') where id = ?", id)).isInstanceOf(Exception.class);
        // deleting an item removes its revisions
        jdbc.update("delete from learning_item where id = ?", id);
        assertThat(count("select count(*) from learning_item_revision")).isZero();
    }

    int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
