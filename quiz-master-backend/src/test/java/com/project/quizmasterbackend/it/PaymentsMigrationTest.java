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
 * V16 (payments) on a scratch schema "it_mig16": built up to V15 with a college quiz that has a price, then migrated. Checks that the
 * default commission is seeded at 20 %, that the college quiz is reported but not changed, and that the database itself refuses what the
 * rules forbid (two entitlements, two open checkouts, refunds past the amount, shares that do not add up). Never touches "public" or "it_test".
 */
@Tag("integration")
class PaymentsMigrationTest {

    static final String SCHEMA = "it_mig16";

    DriverManagerDataSource ds;
    JdbcTemplate jdbc;

    @BeforeEach
    void freshSchema() {
        String base = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/quizmaster");
        ds = new DriverManagerDataSource(base + "?currentSchema=" + SCHEMA, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        flyway("15").clean();
        flyway("15").migrate();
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

    long org(String type, String slug) {
        return jdbc.queryForObject("insert into organisation (type, name, slug, status) values (?, ?, ?, 'ACTIVE') returning id", Long.class, type, slug, slug);
    }

    long quiz(long orgId, String slug, long price) {
        return jdbc.queryForObject("insert into quizzes (title, description, is_active, owner_organisation_id, slug, status, visibility, price_paise) "
                + "values (?, 'd', true, ?, ?, 'PUBLISHED', 'PUBLIC', ?) returning quiz_id", Long.class, slug, orgId, slug, price);
    }

    @Test
    void theDefaultCommissionIsSeededAndACollegeQuizWithAPriceIsReportedNotChanged() {
        long college = org("COLLEGE", "mig16-college");
        long creator = org("INDIVIDUAL", "mig16-creator");
        long platform = jdbc.queryForObject("select id from organisation where type = 'PLATFORM'", Long.class);
        long priced = quiz(college, "college-priced", 4900);
        long collegeFree = quiz(college, "college-free", 0);
        long creatorPaid = quiz(creator, "creator-paid", 9900);
        long platformPaid = quiz(platform, "platform-paid", 1500);

        flyway(null).migrate();

        assertThat(jdbc.queryForObject("select rate from commission_config where seller_user_id is null", java.math.BigDecimal.class)).isEqualByComparingTo("20.00");
        assertThat(jdbc.queryForObject("select count(*) from commission_config", Integer.class)).isEqualTo(1);

        assertThat(jdbc.queryForList("select ref_id from migration_issue where kind = 'COLLEGE_QUIZ_PRICED'", Long.class)).containsExactly(priced);
        assertThat(jdbc.queryForObject("select price_paise from quizzes where quiz_id = ?", Long.class, priced)).as("reported, not changed").isEqualTo(4900);
        assertThat(jdbc.queryForObject("select price_paise from quizzes where quiz_id = ?", Long.class, creatorPaid)).isEqualTo(9900);
        assertThat(jdbc.queryForObject("select price_paise from quizzes where quiz_id = ?", Long.class, platformPaid)).isEqualTo(1500);
        assertThat(jdbc.queryForObject("select price_paise from quizzes where quiz_id = ?", Long.class, collegeFree)).isZero();
    }

    String payment(long buyer, long quiz, String status, String ref, long amount, long commission, long seller, long refunded) {
        jdbc.update("insert into payment (public_ref, user_id, quiz_id, amount_paise, gateway, status, commission_rate, commission_paise, seller_amount_paise, "
                + "refunded_paise, idempotency_key) values (?, ?, ?, ?, 'DEMO', ?, 20, ?, ?, ?, ?)", ref, buyer, quiz, amount, status, commission, seller, refunded, "k-" + ref);
        return ref;
    }

    @Test
    void theDatabaseRefusesWhatTheRulesForbid() {
        long creator = org("INDIVIDUAL", "mig16-rules");
        long q = quiz(creator, "rules-quiz", 1000);
        long q2 = quiz(creator, "rules-quiz-2", 1000);
        long buyer = user("mig16-buyer");
        flyway(null).migrate();

        // shares must add up to the amount, and a refund can never pass what was paid
        assertThatThrownBy(() -> payment(buyer, q, "PAID", "QP-AAAA-AAAA", 1000, 200, 700, 0)).as("shares do not add up").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> payment(buyer, q, "PAID", "QP-AAAA-BBBB", 1000, 200, 800, 1001)).as("refund past the amount").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> payment(buyer, q, "SHIPPED", "QP-AAAA-CCCC", 1000, 200, 800, 0)).as("unknown status").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> payment(buyer, q, "PAID", "QP-AAAA-DDDD", 0, 0, 0, 0)).as("a zero price is not a sale").isInstanceOf(Exception.class);

        // one entitlement per person and quiz (PAID and PARTIALLY_REFUNDED both count), but a REFUNDED one makes room for a new purchase
        payment(buyer, q, "PAID", "QP-BBBB-AAAA", 1000, 200, 800, 0);
        assertThatThrownBy(() -> payment(buyer, q, "PAID", "QP-BBBB-BBBB", 1000, 200, 800, 0)).as("second PAID").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> payment(buyer, q, "PARTIALLY_REFUNDED", "QP-BBBB-CCCC", 1000, 200, 800, 100)).as("second entitlement").isInstanceOf(Exception.class);
        jdbc.update("update payment set status = 'REFUNDED', refunded_paise = 1000 where public_ref = 'QP-BBBB-AAAA'");
        payment(buyer, q, "PENDING", "QP-BBBB-DDDD", 1000, 200, 800, 0);

        // one open checkout per person and quiz; a failed one does not block a new one
        assertThatThrownBy(() -> payment(buyer, q, "CREATED", "QP-BBBB-EEEE", 1000, 200, 800, 0)).as("second open checkout").isInstanceOf(Exception.class);
        payment(buyer, q2, "FAILED", "QP-CCCC-AAAA", 1000, 200, 800, 0);
        payment(buyer, q2, "PENDING", "QP-CCCC-BBBB", 1000, 200, 800, 0);

        // the public reference and the gateway ids are unique
        assertThatThrownBy(() -> payment(buyer, q2, "FAILED", "QP-CCCC-AAAA", 1000, 200, 800, 0)).as("duplicate reference").isInstanceOf(Exception.class);
        jdbc.update("update payment set gateway_payment_intent_id = 'pi_1' where public_ref = 'QP-CCCC-BBBB'");
        assertThatThrownBy(() -> jdbc.update("update payment set gateway_payment_intent_id = 'pi_1' where public_ref = 'QP-CCCC-AAAA'")).isInstanceOf(Exception.class);

        // webhook events are recorded once
        jdbc.update("insert into payment_event (gateway_event_id, type, payload_hash) values ('evt_1', 'x', 'h')");
        assertThatThrownBy(() -> jdbc.update("insert into payment_event (gateway_event_id, type, payload_hash) values ('evt_1', 'x', 'h')")).isInstanceOf(Exception.class);

        // refunds: known statuses, one waiting request per payment, positive amounts
        long pid = jdbc.queryForObject("select id from payment where public_ref = 'QP-CCCC-BBBB'", Long.class);
        jdbc.update("insert into refund (payment_id, amount_paise, status) values (?, 100, 'REQUESTED')", pid);
        assertThatThrownBy(() -> jdbc.update("insert into refund (payment_id, amount_paise, status) values (?, 100, 'REQUESTED')", pid)).as("second waiting request").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update("insert into refund (payment_id, amount_paise, status) values (?, 100, 'MAYBE')", pid)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update("insert into refund (payment_id, amount_paise, status) values (?, 0, 'APPROVED')", pid)).isInstanceOf(Exception.class);
        jdbc.update("insert into refund (payment_id, amount_paise, status) values (?, 100, 'REJECTED')", pid); // closed ones do not count

        // one earning per payment; a creator cannot be refunded more than they earned
        jdbc.update("insert into creator_earning (payment_id, seller_user_id, gross_paise, commission_paise, net_paise, status) values (?, ?, 1000, 200, 800, 'HELD')", pid, buyer);
        assertThatThrownBy(() -> jdbc.update("insert into creator_earning (payment_id, seller_user_id, gross_paise, commission_paise, net_paise, status) values (?, ?, 1000, 200, 800, 'HELD')", pid, buyer))
                .as("second earning").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update("update creator_earning set refunded_paise = 801")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update("update creator_earning set status = 'GONE'")).isInstanceOf(Exception.class);

        // commission: one default, one override per creator, 0-100 only
        assertThatThrownBy(() -> jdbc.update("insert into commission_config (seller_user_id, rate) values (null, 10)")).as("second default").isInstanceOf(Exception.class);
        jdbc.update("insert into commission_config (seller_user_id, rate) values (?, 12.50)", buyer);
        assertThatThrownBy(() -> jdbc.update("insert into commission_config (seller_user_id, rate) values (?, 15)", buyer)).as("second override").isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update("update commission_config set rate = 100.01")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jdbc.update("update commission_config set rate = -1")).isInstanceOf(Exception.class);

        // settlements are recorded once per gateway reference
        jdbc.update("insert into settlement (seller_user_id, amount_paise, gateway, reference, status) values (?, 800, 'STRIPE', 'tr_1', 'PAID')", buyer);
        assertThatThrownBy(() -> jdbc.update("insert into settlement (seller_user_id, amount_paise, gateway, reference, status) values (?, 800, 'STRIPE', 'tr_1', 'PAID')", buyer))
                .isInstanceOf(Exception.class);

        // an email can carry the payment receipt
        jdbc.update("insert into email_outbox (template, to_address, subject, body_html, body_text, status) values ('t', 'x@example.test', 's', 'h', 't', 'QUEUED')");
        long mail = jdbc.queryForObject("select id from email_outbox limit 1", Long.class);
        jdbc.update("insert into email_attachment (outbox_id, filename, kind, ref_id) values (?, 'receipt.pdf', 'PAYMENT_RECEIPT', 1)", mail);
        assertThatThrownBy(() -> jdbc.update("insert into email_attachment (outbox_id, filename, kind, ref_id) values (?, 'f.pdf', 'PHOTO', 1)", mail)).isInstanceOf(Exception.class);
    }

    @Test
    void ordinaryDataKeepsWorkingAfterTheMigration() {
        long u = user("mig16-old");
        flyway(null).migrate();
        assertThat(jdbc.queryForObject("select count(*) from users where user_id = ?", Integer.class, u)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from payment", Integer.class)).isZero();
    }
}
