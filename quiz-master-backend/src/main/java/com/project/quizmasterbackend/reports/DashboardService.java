package com.project.quizmasterbackend.reports;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.reports.Dashboard.Metric;
import com.project.quizmasterbackend.reports.Dashboard.Point;
import com.project.quizmasterbackend.reports.Dashboard.Series;
import com.project.quizmasterbackend.reports.Dashboard.Table;
import com.project.quizmasterbackend.reports.ReportColumn.Type;
import com.project.quizmasterbackend.reports.ReportScope.Kind;
import com.project.quizmasterbackend.services.PublicRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dashboards, worked out live with aggregate SQL (no rows are loaded to be counted in memory) and kept for a few minutes
 * ({@code app.dashboard.cache-seconds}, default 300) per (dashboard, person, organisation, period). {@code refresh=true} skips the kept copy
 * (at most 12 times a minute per person). Each role gets the dashboard of its own scope; a request for another role's dashboard is a 403.
 * The numbers use the same scope rules as the reports, so a dashboard and the matching report always agree.
 */
@Service
public class DashboardService {

    public static final int DEFAULT_DAYS = 30;
    public static final int MAX_DAYS = 365;
    private static final int MAX_CACHE_ENTRIES = 2000;
    private static final ZoneId IST = ReportFilters.IST;
    private static final String PAID = "('PAID', 'PARTIALLY_REFUNDED', 'REFUNDED')";
    private static final String DAY_FORMAT = "yyyy-MM-dd";

    public record Available(String type, String title) {
    }

    private record Cached(Dashboard dashboard, Instant at) {
    }

    private final JdbcTemplate jdbc;
    private final ReportScopes scopes;
    private final PublicRateLimiter limiter;
    private final long cacheSeconds;
    private final ConcurrentHashMap<String, Cached> cache = new ConcurrentHashMap<>();

    public DashboardService(JdbcTemplate jdbc, ReportScopes scopes, PublicRateLimiter limiter,
                            @Value("${app.dashboard.cache-seconds:300}") long cacheSeconds) {
        this.jdbc = jdbc;
        this.scopes = scopes;
        this.limiter = limiter;
        this.cacheSeconds = Math.max(0, cacheSeconds);
    }

    // ---------------------------------------------------------------- entry points

    /** The dashboards the caller may open: the one of their own role, and "student" (their own results) for everyone. */
    public List<Available> available() {
        ReportScope s = scopes.current();
        List<Available> out = new ArrayList<>();
        out.add(new Available(typeOf(s.kind()), titleOf(typeOf(s.kind()))));
        if (s.kind() != Kind.STUDENT) out.add(new Available("student", titleOf("student")));
        return out;
    }

    /** The dashboard of one type. 403 DASHBOARD_NOT_ALLOWED for another role's, 400 for an unknown type or a period outside 1-365 days. */
    @Transactional(readOnly = true)
    public Dashboard get(String type, Integer daysParam, boolean refresh) {
        ReportScope s = scopes.current();
        String t = type == null ? "" : type.toLowerCase(java.util.Locale.ROOT);
        if (!List.of("platform", "college", "teacher", "creator", "student").contains(t)) throw new FieldValidationException("type", "Unknown dashboard");
        if (!t.equals(typeOf(s.kind())) && !t.equals("student")) {
            throw new ApiException(HttpStatus.FORBIDDEN, "DASHBOARD_NOT_ALLOWED", "Your role cannot open this dashboard.");
        }
        int days = daysParam == null ? DEFAULT_DAYS : daysParam;
        if (days < 1 || days > MAX_DAYS) throw new FieldValidationException("days", "Use 1 to " + MAX_DAYS);

        String key = t + "|u" + s.userId() + "|o" + s.organisationId() + "|d" + new java.util.TreeSet<>(s.departmentIds()) + "|" + days;
        if (refresh) {
            limiter.check("dashboard-refresh:user:" + s.userId(), 12, Duration.ofMinutes(1));
        } else {
            Cached hit = cache.get(key);
            if (hit != null && hit.at().plusSeconds(cacheSeconds).isAfter(Instant.now())) return hit.dashboard().withCached(true);
        }
        Dashboard d = build(t, s, days);
        if (cacheSeconds > 0) {
            if (cache.size() >= MAX_CACHE_ENTRIES) evictExpired();
            if (cache.size() < MAX_CACHE_ENTRIES) cache.put(key, new Cached(d, Instant.now()));
        }
        return d;
    }

    /** Forgets every kept dashboard (used by tests and after bulk changes). */
    public void clearCache() {
        cache.clear();
    }

    private void evictExpired() {
        Instant limit = Instant.now().minusSeconds(cacheSeconds);
        for (Iterator<Map.Entry<String, Cached>> it = cache.entrySet().iterator(); it.hasNext(); ) {
            if (it.next().getValue().at().isBefore(limit)) it.remove();
        }
    }

    private static String typeOf(Kind k) {
        return switch (k) {
            case ADMIN -> "platform";
            case COLLEGE_ADMIN -> "college";
            case TEACHER -> "teacher";
            case CREATOR -> "creator";
            case STUDENT -> "student";
        };
    }

    private static String titleOf(String type) {
        return switch (type) {
            case "platform" -> "Platform dashboard";
            case "college" -> "College dashboard";
            case "teacher" -> "Teacher dashboard";
            case "creator" -> "Creator dashboard";
            default -> "My results";
        };
    }

    // ---------------------------------------------------------------- one build

    /** The period of one build: from the first day (start, India time) to the end of the last day (exclusive). */
    private record Period(LocalDate first, LocalDate last, Timestamp start, Timestamp end, int days) {
        static Period of(int days) {
            LocalDate last = LocalDate.now(IST);
            LocalDate first = last.minusDays(days - 1L);
            return new Period(first, last, Timestamp.from(first.atStartOfDay(IST).toInstant()), Timestamp.from(last.plusDays(1).atStartOfDay(IST).toInstant()), days);
        }
    }

    private Dashboard build(String type, ReportScope s, int days) {
        Period p = Period.of(days);
        List<Metric> metrics = new ArrayList<>();
        List<Series> series = new ArrayList<>();
        List<Table> tables = new ArrayList<>();
        switch (type) {
            case "platform" -> platform(p, metrics, series, tables);
            case "college" -> college(s, p, metrics, series, tables);
            case "teacher" -> teacher(s, p, metrics, series, tables);
            case "creator" -> creator(s, p, metrics, series, tables);
            default -> student(s, p, metrics, series, tables);
        }
        Instant now = Instant.now();
        return new Dashboard(type, titleOf(type), days, p.first().toString(), p.last().toString(), now.toString(),
                java.time.format.DateTimeFormatter.ofPattern(DAY_FORMAT + " HH:mm", java.util.Locale.ROOT).format(now.atZone(IST)), false,
                List.copyOf(metrics), List.copyOf(series), List.copyOf(tables));
    }

    // ---------------------------------------------------------------- platform

    private void platform(Period p, List<Metric> m, List<Series> series, List<Table> tables) {
        Map<String, Object> orgs = jdbc.queryForMap("select count(*) filter (where type = 'COLLEGE' and status = 'ACTIVE') as active, "
                + "count(*) filter (where type = 'COLLEGE' and status = 'APPLIED') as pending from organisation");
        Map<String, Object> people = jdbc.queryForMap("select count(distinct user_id) filter (where role = 'CREATOR') as creators, "
                + "count(distinct user_id) filter (where role = 'TEACHER') as teachers, count(distinct user_id) filter (where role = 'STUDENT') as students "
                + "from membership where status = 'ACTIVE'");
        Map<String, Object> quizzes = jdbc.queryForMap("select count(*) filter (where status = 'DRAFT') as draft, count(*) filter (where status = 'PUBLISHED') as published, "
                + "count(*) filter (where status = 'ARCHIVED') as archived, count(*) filter (where status = 'PUBLISHED' and visibility = 'PUBLIC') as pub from quizzes");
        Map<String, Object> attempts = attemptStats("a.status <> 'IN_PROGRESS' and a.started_at >= ? and a.started_at < ?", p.start(), p.end());
        Map<String, Object> sales = jdbc.queryForMap("select count(*) as n, coalesce(sum(amount_paise), 0) as gross, coalesce(sum(commission_paise), 0) as commission, "
                + "coalesce(sum(refunded_paise), 0) as refunded from payment where gateway <> 'DEMO' and status in " + PAID + " and paid_at >= ? and paid_at < ?", p.start(), p.end());
        Map<String, Object> mail = jdbc.queryForMap("select count(*) filter (where status = 'SENT') as sent, count(*) filter (where status = 'FAILED') as failed "
                + "from email_outbox where created_at >= ? and created_at < ?", p.start(), p.end());
        Long users = jdbc.queryForObject("select count(*) from users", Long.class);
        Long learning = jdbc.queryForObject("select count(*) from learning_item where status = 'PUBLISHED'", Long.class);

        m.add(count("collegesActive", "Colleges (active)", orgs.get("active"), "Colleges that can use the platform now."));
        m.add(count("collegesPending", "Colleges (waiting for approval)", orgs.get("pending"), "Colleges that applied and have not been decided yet."));
        m.add(count("creators", "Creators", people.get("creators"), "People with an active creator workspace."));
        m.add(count("teachers", "Teachers", people.get("teachers"), "People who are an active teacher in at least one college."));
        m.add(count("students", "Students", people.get("students"), "People who are an active student in at least one college."));
        m.add(count("users", "All users", users, "Every account on the platform."));
        m.add(count("quizzesDraft", "Quizzes (draft)", quizzes.get("draft"), "Quizzes not yet published."));
        m.add(count("quizzesPublished", "Quizzes (published)", quizzes.get("published"), "Quizzes people can take now."));
        m.add(count("quizzesArchived", "Quizzes (archived)", quizzes.get("archived"), "Quizzes taken off, with their results kept."));
        m.add(count("quizzesPublic", "Public quizzes", quizzes.get("pub"), "Published quizzes anyone can find."));
        m.add(count("attempts", "Attempts in the period", attempts.get("n"), "Finished attempts started in the period."));
        m.add(percent("averageScore", "Average score", attempts.get("avg"), "Average percentage of marked attempts in the period."));
        m.add(percent("passRate", "Pass rate", attempts.get("pass"), "Share of marked attempts that passed, in the period."));
        m.add(count("paidSales", "Paid sales", sales.get("n"), "Real payments in the period (demo payments are not counted)."));
        m.add(money("grossSales", "Gross sales", sales.get("gross"), "Money paid by buyers in the period, real payments only."));
        m.add(money("commission", "Platform commission", sales.get("commission"), "The platform's share of those sales."));
        m.add(money("refunds", "Refunds", sales.get("refunded"), "Refunded part of the sales made in the period."));
        m.add(count("learningPublished", "Learning items (published)", learning, "Tutorials, blogs and PDF notes people can read now."));
        m.add(count("emailsSent", "Emails sent", mail.get("sent"), "Emails delivered in the period."));
        m.add(count("emailsFailed", "Emails failed", mail.get("failed"), "Emails that could not be delivered in the period."));

        series.add(daily("attempts", "Attempts per day", "COUNT", p, "quiz_attempt a", "a.started_at", "count(*)", "a.status <> 'IN_PROGRESS'"));
        series.add(daily("sales", "Sales per day (real)", "INR", p, "payment x", "x.paid_at", "round(coalesce(sum(x.amount_paise), 0) / 100.0, 2)",
                "x.gateway <> 'DEMO' and x.status in " + PAID));
        series.add(daily("signups", "Sign-ups per day", "COUNT", p, "users x", "x.created_at", "count(*)", "true"));

        tables.add(top("topQuizzes", "Top quizzes by attempts", "quiz", "q.title", "q.quiz_id, q.title, o.name", "o.name", p, "true"));
        tables.add(top("topCreators", "Top creators by attempts", "creator", "o.name", "o.id, o.name", null, p, "o.type = 'INDIVIDUAL'"));
        tables.add(top("topColleges", "Top colleges by attempts", "college", "o.name", "o.id, o.name", null, p, "o.type = 'COLLEGE'"));
    }

    /** Top five by attempts in the period; {@code second} is an extra text column (the college of a quiz) or null. */
    private Table top(String key, String title, String label, String nameExpr, String groupBy, String second, Period p, String extraWhere) {
        List<ReportColumn> cols = new ArrayList<>();
        cols.add(ReportColumn.text("name", label.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + label.substring(1)));
        if (second != null) cols.add(ReportColumn.text("college", "College"));
        cols.add(ReportColumn.of("attempts", "Attempts", Type.INT));
        String sql = "select " + nameExpr + (second != null ? ", " + second : "") + ", count(*) from quiz_attempt a join quizzes q on q.quiz_id = a.quiz_id "
                + "join organisation o on o.id = a.organisation_id where a.status <> 'IN_PROGRESS' and a.started_at >= ? and a.started_at < ? and " + extraWhere
                + " group by " + groupBy + " order by count(*) desc, " + groupBy.split(",")[0] + " desc limit 5";
        int width = cols.size();
        List<List<Object>> rows = jdbc.query(sql, (rs, i) -> {
            List<Object> r = new ArrayList<>(width);
            for (int c = 1; c <= width; c++) r.add(c == width ? (Object) rs.getLong(c) : rs.getString(c));
            return r;
        }, p.start(), p.end());
        return new Table(key, title, cols, rows);
    }

    // ---------------------------------------------------------------- college

    private void college(ReportScope s, Period p, List<Metric> m, List<Series> series, List<Table> tables) {
        long org = s.organisationId();
        Map<String, Object> people = jdbc.queryForMap("select count(*) filter (where role = 'COLLEGE_ADMIN' and status = 'ACTIVE') as admins, "
                + "count(*) filter (where role = 'TEACHER' and status = 'ACTIVE') as teachers, count(*) filter (where role = 'STUDENT' and status = 'ACTIVE') as students, "
                + "count(*) filter (where status = 'PENDING') as pending from membership where organisation_id = ?", org);
        Map<String, Object> quizzes = jdbc.queryForMap("select count(*) filter (where status = 'DRAFT') as draft, count(*) filter (where status = 'PUBLISHED') as published, "
                + "count(*) filter (where status = 'ARCHIVED') as archived from quizzes where owner_organisation_id = ?", org);
        Map<String, Object> attempts = attemptStats("a.organisation_id = ? and a.status <> 'IN_PROGRESS' and a.started_at >= ? and a.started_at < ?", org, p.start(), p.end());
        Long pending = jdbc.queryForObject("select count(*) from quiz_attempt a where a.organisation_id = ? and a.status = 'SUBMITTED'", Long.class, org);
        Long learning = jdbc.queryForObject("select count(*) from learning_item where organisation_id = ? and status = 'PUBLISHED'", Long.class, org);

        m.add(count("collegeAdmins", "College admins", people.get("admins"), "Active admins of this college."));
        m.add(count("teachers", "Teachers", people.get("teachers"), "Active teachers."));
        m.add(count("students", "Students", people.get("students"), "Active students."));
        m.add(count("pendingMembers", "Waiting to join", people.get("pending"), "People who asked to join and wait for approval."));
        m.add(count("quizzesDraft", "Quizzes (draft)", quizzes.get("draft"), "Quizzes not yet published."));
        m.add(count("quizzesPublished", "Quizzes (published)", quizzes.get("published"), "Quizzes students can take now."));
        m.add(count("quizzesArchived", "Quizzes (archived)", quizzes.get("archived"), "Quizzes taken off, with their results kept."));
        m.add(count("attempts", "Attempts in the period", attempts.get("n"), "Finished attempts started in the period."));
        m.add(percent("averageScore", "Average score", attempts.get("avg"), "Average percentage of marked attempts in the period."));
        m.add(percent("passRate", "Pass rate", attempts.get("pass"), "Share of marked attempts that passed, in the period."));
        m.add(count("pendingEvaluations", "Waiting for marking", pending, "Submitted attempts with answers to mark by hand (all time)."));
        m.add(count("learningPublished", "Learning items (published)", learning, "Tutorials, blogs and PDF notes of this college that people can read now."));

        series.add(daily("attempts", "Attempts per day", "COUNT", p, "quiz_attempt a", "a.started_at", "count(*)", "a.status <> 'IN_PROGRESS' and a.organisation_id = " + org));

        tables.add(new Table("departments", "Departments", List.of(ReportColumn.text("department", "Department"), ReportColumn.of("students", "Students", Type.INT),
                ReportColumn.of("teachers", "Teachers", Type.INT), ReportColumn.of("attempts", "Attempts in the period", Type.INT),
                ReportColumn.of("average", "Average %", Type.PERCENT), ReportColumn.of("passRate", "Pass rate %", Type.PERCENT)),
                rows("select d.name, "
                        + "(select count(*) from membership_department md join membership m on m.id = md.membership_id where md.department_id = d.id and m.role = 'STUDENT' and m.status = 'ACTIVE'), "
                        + "(select count(*) from membership_department md join membership m on m.id = md.membership_id where md.department_id = d.id and m.role = 'TEACHER' and m.status = 'ACTIVE'), "
                        + "x.n, x.avg, x.pass from department d left join lateral (select count(*) filter (where a.status <> 'IN_PROGRESS') as n, "
                        + "round(avg(" + ReportCatalog.PCT + ") filter (where " + ReportCatalog.FINAL + "), 2) as avg, " + ReportCatalog.PASS_RATE + " as pass "
                        + "from quiz_attempt a where a.organisation_id = d.organisation_id and a.started_at >= ? and a.started_at < ? and a.user_id in ("
                        + "select m2.user_id from membership m2 join membership_department md2 on md2.membership_id = m2.id where md2.department_id = d.id and m2.role = 'STUDENT')) x on true "
                        + "where d.organisation_id = ? and d.status = 'ACTIVE' order by d.name limit 100",
                        new Type[]{Type.TEXT, Type.INT, Type.INT, Type.INT, Type.PERCENT, Type.PERCENT}, p.start(), p.end(), org)));
        tables.add(quizPerformance("topQuizzes", "Best performing quizzes", "desc", p, org));
        tables.add(quizPerformance("bottomQuizzes", "Quizzes that need attention", "asc", p, org));
        tables.add(new Table("recentActivity", "Recent activity", List.of(ReportColumn.of("when", "When", Type.DATETIME), ReportColumn.text("action", "What happened"),
                ReportColumn.text("target", "About")),
                rows("select (at at time zone 'Asia/Kolkata'), action, coalesce(target_type, '') from audit_log where organisation_id = ? order by id desc limit 10",
                        new Type[]{Type.DATETIME, Type.TEXT, Type.TEXT}, org)));
    }

    private Table quizPerformance(String key, String title, String direction, Period p, long org) {
        return new Table(key, title, List.of(ReportColumn.text("quiz", "Quiz"), ReportColumn.of("attempts", "Attempts", Type.INT), ReportColumn.of("average", "Average %", Type.PERCENT),
                ReportColumn.of("passRate", "Pass rate %", Type.PERCENT)),
                rows("select q.title, count(*), round(avg(" + ReportCatalog.PCT + "), 2), " + ReportCatalog.PASS_RATE + " from quiz_attempt a join quizzes q on q.quiz_id = a.quiz_id "
                                + "where a.organisation_id = ? and " + ReportCatalog.FINAL + " and a.started_at >= ? and a.started_at < ? group by q.quiz_id, q.title "
                                + "order by avg(" + ReportCatalog.PCT + ") " + direction + " nulls last, q.quiz_id desc limit 5",
                        new Type[]{Type.TEXT, Type.INT, Type.PERCENT, Type.PERCENT}, org, p.start(), p.end()));
    }

    // ---------------------------------------------------------------- teacher

    private void teacher(ReportScope s, Period p, List<Metric> m, List<Series> series, List<Table> tables) {
        Sql scope = new Sql();
        ReportCatalog.attemptScope(s, scope);
        String sc = scope.where();
        List<Object> sa = scope.args();

        Map<String, Object> quizzes = jdbc.queryForMap("select count(*) filter (where status = 'DRAFT') as draft, count(*) filter (where status = 'PUBLISHED') as published "
                + "from quizzes where owner_organisation_id = ? and created_by = ?", s.organisationId(), s.userId());
        Map<String, Object> attempts = attemptStats(sc + " and a.status <> 'IN_PROGRESS' and a.started_at >= ? and a.started_at < ?", concat(sa, p.start(), p.end()));
        Long pending = jdbc.queryForObject("select count(*) from quiz_attempt a where " + sc + " and a.status = 'SUBMITTED'", Long.class, sa.toArray());
        Long students = s.departmentIds().isEmpty() ? 0L : jdbc.queryForObject("select count(distinct m.user_id) from membership m join membership_department md on md.membership_id = m.id "
                + "where m.organisation_id = ? and m.role = 'STUDENT' and m.status = 'ACTIVE' and md.department_id in (" + marks(s.departmentIds().size()) + ")",
                Long.class, concat(new ArrayList<Object>(List.of(s.organisationId())), s.departmentIds().toArray()));

        // at risk: the last three marked attempts of the student were all below the pass mark
        String riskFrom = "(select a.user_id, " + ReportCatalog.PCT + " as pct, a.passed, row_number() over (partition by a.user_id order by a.id desc) as rn from quiz_attempt a where "
                + sc + " and " + ReportCatalog.FINAL + " and a.passed is not null) x";
        List<List<Object>> risk = jdbc.query("select " + ReportCatalog.name("u") + ", u.username, round(avg(x.pct), 2), count(*) over () from " + riskFrom + " join users u on u.user_id = x.user_id "
                        + "where x.rn <= 3 group by u.user_id, u.first_name, u.last_name, u.username having count(*) = 3 and bool_and(x.passed is false) order by avg(x.pct) asc, u.user_id limit 10",
                (rs, i) -> {
                    List<Object> r = new ArrayList<>();
                    r.add(rs.getString(1));
                    r.add(rs.getString(2));
                    r.add(rs.getBigDecimal(3));
                    r.add(rs.getLong(4));
                    return r;
                }, sa.toArray());
        long atRisk = risk.isEmpty() ? 0 : (Long) risk.get(0).get(3);
        List<List<Object>> riskRows = new ArrayList<>();
        for (List<Object> r : risk) riskRows.add(List.of(r.get(0), r.get(1), r.get(2)));

        m.add(count("quizzesDraft", "My quizzes (draft)", quizzes.get("draft"), "Quizzes you created that are not yet published."));
        m.add(count("quizzesPublished", "My quizzes (published)", quizzes.get("published"), "Quizzes you created that students can take now."));
        m.add(count("students", "Students in my departments", students, "Active students of your departments."));
        m.add(count("attempts", "Attempts in the period", attempts.get("n"), "Finished attempts of your departments' students, started in the period."));
        m.add(percent("averageScore", "Average score", attempts.get("avg"), "Average percentage of marked attempts in the period."));
        m.add(percent("passRate", "Pass rate", attempts.get("pass"), "Share of marked attempts that passed, in the period."));
        m.add(count("pendingEvaluations", "Waiting for marking", pending, "Submitted attempts of your students with answers to mark by hand (all time)."));
        m.add(count("atRisk", "Students at risk", atRisk, "Students who failed their last three marked attempts."));

        series.add(daily("attempts", "Attempts per day", "COUNT", p, "quiz_attempt a", "a.started_at", "count(*)", "a.status <> 'IN_PROGRESS' and " + inlined(sc, sa)));

        tables.add(new Table("averageByQuiz", "Average by quiz", List.of(ReportColumn.text("quiz", "Quiz"), ReportColumn.of("attempts", "Attempts", Type.INT),
                ReportColumn.of("average", "Average %", Type.PERCENT), ReportColumn.of("passRate", "Pass rate %", Type.PERCENT)),
                rows("select q.title, count(*), round(avg(" + ReportCatalog.PCT + "), 2), " + ReportCatalog.PASS_RATE + " from quiz_attempt a join quizzes q on q.quiz_id = a.quiz_id where "
                                + sc + " and " + ReportCatalog.FINAL + " and a.started_at >= ? and a.started_at < ? group by q.quiz_id, q.title order by count(*) desc, q.quiz_id desc limit 10",
                        new Type[]{Type.TEXT, Type.INT, Type.PERCENT, Type.PERCENT}, concat(sa, p.start(), p.end()))));
        tables.add(new Table("atRiskStudents", "Students at risk", List.of(ReportColumn.text("student", "Student"), ReportColumn.text("username", "Username"),
                ReportColumn.of("average", "Average of last 3 %", Type.PERCENT)), riskRows));
    }

    // ---------------------------------------------------------------- creator

    private void creator(ReportScope s, Period p, List<Metric> m, List<Series> series, List<Table> tables) {
        long org = s.organisationId();
        Map<String, Object> quizzes = jdbc.queryForMap("select count(*) filter (where status = 'DRAFT') as draft, count(*) filter (where status = 'PUBLISHED') as published, "
                + "count(*) filter (where status = 'ARCHIVED') as archived from quizzes where owner_organisation_id = ?", org);
        Map<String, Object> attempts = attemptStats("a.organisation_id = ? and a.status <> 'IN_PROGRESS' and a.started_at >= ? and a.started_at < ?", org, p.start(), p.end());
        Map<String, Object> sales = jdbc.queryForMap("select count(*) filter (where gateway <> 'DEMO') as real_n, coalesce(sum(amount_paise) filter (where gateway <> 'DEMO'), 0) as real_gross, "
                + "count(*) filter (where gateway = 'DEMO') as demo_n from payment where seller_user_id = ? and status in " + PAID + " and paid_at >= ? and paid_at < ?",
                s.userId(), p.start(), p.end());
        Map<String, Object> earn = jdbc.queryForMap("select coalesce(sum(e.net_paise) filter (where p.gateway <> 'DEMO' and e.status in ('HELD', 'PENDING')), 0) as held, "
                + "coalesce(sum(e.net_paise) filter (where p.gateway <> 'DEMO' and e.status = 'AVAILABLE'), 0) as available, "
                + "coalesce(sum(e.net_paise) filter (where p.gateway <> 'DEMO' and e.status = 'PAID_OUT'), 0) as paid_out, "
                + "coalesce(sum(e.net_paise) filter (where p.gateway <> 'DEMO' and e.status <> 'REVERSED'), 0) as net, "
                + "coalesce(sum(e.net_paise) filter (where p.gateway = 'DEMO' and e.status <> 'REVERSED'), 0) as demo_net "
                + "from creator_earning e join payment p on p.id = e.payment_id where e.seller_user_id = ?", s.userId());
        Map<String, Object> learning = jdbc.queryForMap("select coalesce(sum(view_count), 0) as views, coalesce(sum(download_count), 0) as downloads from learning_item "
                + "where organisation_id = ? and status = 'PUBLISHED'", org);

        m.add(count("quizzesDraft", "Quizzes (draft)", quizzes.get("draft"), "Quizzes not yet published."));
        m.add(count("quizzesPublished", "Quizzes (published)", quizzes.get("published"), "Quizzes people can take now."));
        m.add(count("quizzesArchived", "Quizzes (archived)", quizzes.get("archived"), "Quizzes taken off, with their results kept."));
        m.add(count("attempts", "Attempts in the period", attempts.get("n"), "Finished attempts on your quizzes, started in the period."));
        m.add(percent("averageScore", "Average score", attempts.get("avg"), "Average percentage of marked attempts in the period."));
        m.add(count("sales", "Sales in the period", sales.get("real_n"), "Real payments for your quizzes in the period."));
        m.add(money("grossSales", "Gross sales in the period", sales.get("real_gross"), "Money paid by buyers in the period, real payments only."));
        m.add(money("netEarnings", "Net earnings (all time)", earn.get("net"), "Your share after the platform commission, real payments only."));
        m.add(money("held", "Held", earn.get("held"), "Earnings still in the holding period."));
        m.add(money("available", "Available for payout", earn.get("available"), "Earnings you can be paid out now."));
        m.add(money("paidOut", "Paid out", earn.get("paid_out"), "Earnings already paid to you."));
        m.add(count("demoSales", "Demo sales in the period", sales.get("demo_n"), "Test payments (no real money). Kept apart from real sales."));
        m.add(money("demoEarnings", "Demo earnings (all time)", earn.get("demo_net"), "Test earnings (no real money)."));
        m.add(count("learningViews", "Learning views", learning.get("views"), "Views of your published learning items."));
        m.add(count("learningDownloads", "Learning downloads", learning.get("downloads"), "Downloads of your published PDF notes."));

        series.add(daily("attempts", "Attempts per day", "COUNT", p, "quiz_attempt a", "a.started_at", "count(*)", "a.status <> 'IN_PROGRESS' and a.organisation_id = " + org));
        series.add(daily("sales", "Sales per day (real)", "INR", p, "payment x", "x.paid_at", "round(coalesce(sum(x.amount_paise), 0) / 100.0, 2)",
                "x.gateway <> 'DEMO' and x.status in " + PAID + " and x.seller_user_id = " + s.userId()));

        tables.add(new Table("topQuizzes", "Top quizzes by attempts", List.of(ReportColumn.text("quiz", "Quiz"), ReportColumn.of("attempts", "Attempts", Type.INT),
                ReportColumn.of("average", "Average %", Type.PERCENT)),
                rows("select q.title, count(*), round(avg(" + ReportCatalog.PCT + ") filter (where " + ReportCatalog.FINAL + "), 2) from quiz_attempt a join quizzes q on q.quiz_id = a.quiz_id "
                                + "where a.organisation_id = ? and a.status <> 'IN_PROGRESS' and a.started_at >= ? and a.started_at < ? group by q.quiz_id, q.title order by count(*) desc, q.quiz_id desc limit 5",
                        new Type[]{Type.TEXT, Type.INT, Type.PERCENT}, org, p.start(), p.end())));
    }

    // ---------------------------------------------------------------- student

    private void student(ReportScope s, Period p, List<Metric> m, List<Series> series, List<Table> tables) {
        long me = s.userId();
        Map<String, Object> attempts = attemptStats("a.user_id = ? and a.status = 'PUBLISHED' and a.started_at >= ? and a.started_at < ?", me, p.start(), p.end());
        List<Map<String, Object>> best = jdbc.queryForList("select " + ReportCatalog.PCT + " as pct, case when q.show_grades then a.grade end as grade from quiz_attempt a "
                + "join quizzes q on q.quiz_id = a.quiz_id where a.user_id = ? and a.status = 'PUBLISHED' order by " + ReportCatalog.PCT + " desc nulls last, a.id desc limit 1", me);
        Long certificates = jdbc.queryForObject("select count(*) from certificate where user_id = ? and status = 'ISSUED'", Long.class, me);

        m.add(count("attempts", "Attempts in the period", attempts.get("n"), "Your results published in the period."));
        m.add(percent("averageScore", "Average score", attempts.get("avg"), "Average percentage of your published results in the period."));
        m.add(percent("passRate", "Pass rate", attempts.get("pass"), "Share of your published results that passed, in the period."));
        m.add(percent("bestScore", "Best score (all time)", best.isEmpty() ? null : best.get(0).get("pct"), "Your highest percentage so far."));
        m.add(new Metric("bestGrade", "Best grade (all time)", best.isEmpty() ? null : best.get(0).get("grade"), "TEXT", "The grade of your best result, when the quiz shows grades."));
        m.add(count("certificates", "Certificates", certificates, "Certificates issued to you."));

        List<List<Object>> last = rows("select (coalesce(a.submitted_at, a.started_at) at time zone 'Asia/Kolkata'), q.title, " + ReportCatalog.PCT + ", "
                        + "case when a.passed is true then 'Passed' when a.passed is false then 'Failed' else '' end from quiz_attempt a join quizzes q on q.quiz_id = a.quiz_id "
                        + "where a.user_id = ? and a.status = 'PUBLISHED' order by a.id desc limit 10",
                new Type[]{Type.DATETIME, Type.TEXT, Type.PERCENT, Type.TEXT}, me);
        List<Point> points = new ArrayList<>();
        for (int i = last.size() - 1; i >= 0; i--) {
            Object pct = last.get(i).get(2);
            points.add(new Point(String.valueOf(last.get(i).get(0)).substring(0, 10), pct == null ? 0 : ((BigDecimal) pct).doubleValue()));
        }
        series.add(new Series("lastResults", "My last 10 results (%)", "PERCENT", points));

        tables.add(new Table("lastResults", "Last 10 results", List.of(ReportColumn.of("date", "Date", Type.DATETIME), ReportColumn.text("quiz", "Quiz"),
                ReportColumn.of("percentage", "Percentage", Type.PERCENT), ReportColumn.text("result", "Result")), last));
        tables.add(new Table("byCategory", "Performance by subject", List.of(ReportColumn.text("category", "Subject"), ReportColumn.of("attempts", "Attempts", Type.INT),
                ReportColumn.of("average", "Average %", Type.PERCENT)),
                rows("select coalesce(c.title, 'Other'), count(*), round(avg(" + ReportCatalog.PCT + "), 2) from quiz_attempt a join quizzes q on q.quiz_id = a.quiz_id "
                                + "left join categories c on c.cat_id = q.category_cat_id where a.user_id = ? and a.status = 'PUBLISHED' group by c.cat_id, c.title order by count(*) desc, c.cat_id limit 20",
                        new Type[]{Type.TEXT, Type.INT, Type.PERCENT}, me)));
    }

    // ---------------------------------------------------------------- helpers

    private static Metric count(String key, String label, Object value, String hint) {
        return new Metric(key, label, value == null ? 0L : ((Number) value).longValue(), "COUNT", hint);
    }

    private static Metric percent(String key, String label, Object value, String hint) {
        return new Metric(key, label, value, "PERCENT", hint);
    }

    private static Metric money(String key, String label, Object paise, String hint) {
        return new Metric(key, label, BigDecimal.valueOf(paise == null ? 0 : ((Number) paise).longValue(), 2), "INR", hint);
    }

    /** n (finished attempts), avg (percentage of marked ones) and pass (pass rate) over the attempts matching the condition (alias a). */
    private Map<String, Object> attemptStats(String where, Object... args) {
        return jdbc.queryForMap("select count(*) as n, round(avg(" + ReportCatalog.PCT + ") filter (where " + ReportCatalog.FINAL + "), 2) as avg, " + ReportCatalog.PASS_RATE
                + " as pass from quiz_attempt a where " + where, args);
    }

    /** One value per day of the period, zero where nothing happened. {@code where} must not contain user input (numbers only). */
    private Series daily(String key, String label, String unit, Period p, String from, String tsColumn, String valueExpr, String where) {
        String alias = from.substring(from.lastIndexOf(' ') + 1);
        String sql = "select to_char(g.d, 'YYYY-MM-DD'), coalesce(c.v, 0) from generate_series(?::date, ?::date, interval '1 day') g(d) left join ("
                + "select (" + tsColumn + " at time zone 'Asia/Kolkata')::date as day, " + valueExpr + " as v from " + from + " where " + where + " and " + tsColumn + " >= ? and " + tsColumn + " < ? "
                + "group by 1) c on c.day = g.d::date order by g.d";
        List<Point> points = jdbc.query(sql, (rs, i) -> new Point(rs.getString(1), rs.getBigDecimal(2).doubleValue()),
                java.sql.Date.valueOf(p.first()), java.sql.Date.valueOf(p.last()), p.start(), p.end());
        if (alias.isEmpty()) throw new IllegalStateException();
        return new Series(key, label, unit, points);
    }

    /** Runs a query and returns rows as lists typed by the column types (money in paise is not used here). */
    private List<List<Object>> rows(String sql, Type[] types, Object... args) {
        return jdbc.query(sql, (rs, i) -> {
            List<Object> r = new ArrayList<>(types.length);
            for (int c = 0; c < types.length; c++) {
                int idx = c + 1;
                r.add(switch (types[c]) {
                    case TEXT -> rs.getString(idx);
                    case INT -> {
                        long v = rs.getLong(idx);
                        yield rs.wasNull() ? null : (Object) v;
                    }
                    case DECIMAL, PERCENT -> {
                        BigDecimal v = rs.getBigDecimal(idx);
                        yield v == null ? null : v.setScale(2, java.math.RoundingMode.HALF_UP);
                    }
                    case MONEY -> {
                        long v = rs.getLong(idx);
                        yield rs.wasNull() ? null : BigDecimal.valueOf(v, 2);
                    }
                    case DATE -> {
                        var d = rs.getObject(idx, LocalDate.class);
                        yield d == null ? null : ReportWriter.DATE.format(d);
                    }
                    case DATETIME -> {
                        var d = rs.getObject(idx, java.time.LocalDateTime.class);
                        yield d == null ? null : ReportWriter.DATE_TIME.format(d);
                    }
                });
            }
            return r;
        }, args);
    }

    private static String marks(int n) {
        return String.join(", ", java.util.Collections.nCopies(n, "?"));
    }

    private static Object[] concat(List<Object> first, Object... more) {
        Object[] out = new Object[first.size() + more.length];
        for (int i = 0; i < first.size(); i++) out[i] = first.get(i);
        System.arraycopy(more, 0, out, first.size(), more.length);
        return out;
    }

    /**
     * Puts the (numeric) scope arguments into the scope condition, for the day-by-day chart whose SQL has no room for positional arguments
     * in front. Only numbers and timestamps made by the server get here, never request text.
     */
    private static String inlined(String condition, List<Object> args) {
        StringBuilder out = new StringBuilder();
        int next = 0;
        for (int i = 0; i < condition.length(); i++) {
            char ch = condition.charAt(i);
            if (ch == '?') {
                Object a = args.get(next++);
                if (!(a instanceof Number)) throw new IllegalStateException("Only numbers can be inlined");
                out.append(((Number) a).longValue());
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }
}
