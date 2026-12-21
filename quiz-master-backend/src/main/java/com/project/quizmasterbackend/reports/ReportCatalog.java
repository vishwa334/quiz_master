package com.project.quizmasterbackend.reports;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.reports.ReportColumn.Type;
import com.project.quizmasterbackend.reports.ReportDef.Built;
import com.project.quizmasterbackend.reports.ReportScope.Kind;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every report: columns, who may run it, the filters it uses and its SQL. All of it is aggregate SQL read in pages by key (no offsets, no
 * rows held in memory). Scope comes first in every query: the platform admin sees all; a college admin and a creator the attempts of their
 * own organisation; a teacher the attempts of students in their departments; a student only their own published results. Filters can only
 * narrow that (AND). Student names and emails are in staff reports only; a creator sees buyers by first name.
 */
@Component
public class ReportCatalog {

    static final String NAME_U = name("u");
    static final String PCT = "coalesce(a.percentage, case when a.max_score > 0 then round(a.score * 100 / a.max_score, 2) end)";
    static final String FINAL = "a.status in ('EVALUATED', 'PUBLISHED')";
    static final String PASS_RATE = "round(100.0 * count(*) filter (where a.passed is true) / nullif(count(*) filter (where a.passed is not null), 0), 2)";
    static final String IST_TZ = " at time zone 'Asia/Kolkata'";
    private static final String REG_NO = "(select m.registration_no from membership m where m.user_id = a.user_id and m.organisation_id = a.organisation_id "
            + "and m.role = 'STUDENT' limit 1)";
    private static final String DEPARTMENTS = "(select string_agg(d.name, ', ' order by d.name) from membership m join membership_department md on md.membership_id = m.id "
            + "join department d on d.id = md.department_id where m.user_id = a.user_id and m.organisation_id = a.organisation_id and m.role = 'STUDENT')";
    private static final String ATTEMPT_FROM = "quiz_attempt a join quizzes q on q.quiz_id = a.quiz_id join users u on u.user_id = a.user_id "
            + "join organisation o on o.id = a.organisation_id";

    private static final Set<String> F_ATTEMPT = Set.of("from", "to", "organisationId", "departmentId", "teacherId", "quizId", "categoryId", "status", "studentId");
    private static final Set<String> F_HISTORY = Set.of("from", "to", "organisationId", "departmentId", "teacherId", "quizId", "categoryId", "studentId");
    private static final Set<String> RESULT_STATUSES = Set.of("SUBMITTED", "EVALUATED", "PUBLISHED");

    private static final Set<Kind> STAFF = EnumSet.of(Kind.ADMIN, Kind.COLLEGE_ADMIN, Kind.TEACHER, Kind.CREATOR);
    private static final Set<Kind> EVERYONE = EnumSet.allOf(Kind.class);
    private static final Set<Kind> COLLEGE_SIDE = EnumSet.of(Kind.ADMIN, Kind.COLLEGE_ADMIN, Kind.TEACHER);

    private final Map<String, ReportDef> defs = new LinkedHashMap<>();

    public ReportCatalog() {
        add(new ReportDef("results", "Results", "One row per finished attempt.", List.of(
                ReportColumn.of("date", "Date", Type.DATETIME), ReportColumn.text("college", "College"), ReportColumn.text("quiz", "Quiz"),
                ReportColumn.text("student", "Student"), ReportColumn.text("username", "Username"), ReportColumn.text("registrationNo", "Registration no"),
                ReportColumn.text("departments", "Departments"), ReportColumn.of("attemptNo", "Attempt", Type.INT), ReportColumn.of("score", "Score", Type.DECIMAL),
                ReportColumn.of("maxScore", "Out of", Type.DECIMAL), ReportColumn.of("percentage", "Percentage", Type.PERCENT), ReportColumn.text("grade", "Grade"),
                ReportColumn.text("result", "Result"), ReportColumn.text("status", "Status"), ReportColumn.of("minutes", "Minutes taken", Type.DECIMAL)),
                EVERYONE, F_ATTEMPT, RESULT_STATUSES, this::results));
        add(new ReportDef("results-by-quiz", "Results by quiz", "One row per quiz: attempts, averages and pass rate.", List.of(
                ReportColumn.text("quiz", "Quiz"), ReportColumn.text("college", "College"), ReportColumn.text("category", "Subject"),
                ReportColumn.of("attempts", "Attempts", Type.INT), ReportColumn.of("students", "Students", Type.INT), ReportColumn.of("average", "Average %", Type.PERCENT),
                ReportColumn.of("highest", "Highest %", Type.PERCENT), ReportColumn.of("lowest", "Lowest %", Type.PERCENT),
                ReportColumn.of("passRate", "Pass rate %", Type.PERCENT), ReportColumn.of("pending", "Waiting for marking", Type.INT)),
                STAFF, F_ATTEMPT, RESULT_STATUSES, this::byQuiz));
        add(new ReportDef("results-by-department", "Results by department", "One row per department of a college (a student in two departments counts in both).", List.of(
                ReportColumn.text("college", "College"), ReportColumn.text("department", "Department"), ReportColumn.of("students", "Students", Type.INT),
                ReportColumn.of("attempts", "Attempts", Type.INT), ReportColumn.of("average", "Average %", Type.PERCENT), ReportColumn.of("passRate", "Pass rate %", Type.PERCENT)),
                COLLEGE_SIDE, F_ATTEMPT, RESULT_STATUSES, this::byDepartment));
        add(new ReportDef("results-by-teacher", "Results by teacher", "One row per quiz author: their quizzes, attempts and pass rate.", List.of(
                ReportColumn.text("teacher", "Teacher"), ReportColumn.text("college", "College"), ReportColumn.of("quizzes", "Quizzes", Type.INT),
                ReportColumn.of("attempts", "Attempts", Type.INT), ReportColumn.of("students", "Students", Type.INT), ReportColumn.of("average", "Average %", Type.PERCENT),
                ReportColumn.of("passRate", "Pass rate %", Type.PERCENT)),
                COLLEGE_SIDE, F_ATTEMPT, RESULT_STATUSES, this::byTeacher));
        add(new ReportDef("student-history", "Student performance history", "One row per student: attempts, averages, best and latest result.", List.of(
                ReportColumn.text("student", "Student"), ReportColumn.text("username", "Username"), ReportColumn.text("college", "College"),
                ReportColumn.of("quizzes", "Quizzes attempted", Type.INT), ReportColumn.of("attempts", "Attempts", Type.INT), ReportColumn.of("average", "Average %", Type.PERCENT),
                ReportColumn.of("best", "Best %", Type.PERCENT), ReportColumn.of("latest", "Latest %", Type.PERCENT), ReportColumn.of("passRate", "Pass rate %", Type.PERCENT),
                ReportColumn.of("lastAttempt", "Last attempt", Type.DATE)),
                EVERYONE, F_HISTORY, Set.of(), this::studentHistory));
        add(new ReportDef("attempts-integrity", "Attempt integrity events", "One row per attempt with a summary of the exam-screen events recorded.", List.of(
                ReportColumn.of("date", "Date", Type.DATETIME), ReportColumn.text("college", "College"), ReportColumn.text("quiz", "Quiz"), ReportColumn.text("student", "Student"),
                ReportColumn.of("attemptNo", "Attempt", Type.INT), ReportColumn.text("status", "Status"), ReportColumn.of("events", "Events recorded", Type.INT),
                ReportColumn.of("flags", "Flagged events", Type.INT), ReportColumn.of("tabSwitches", "Tab switches", Type.INT), ReportColumn.of("fullscreenExits", "Fullscreen exits", Type.INT),
                ReportColumn.of("clipboard", "Copy/paste/cut blocked", Type.INT), ReportColumn.of("leftPage", "Left the page", Type.INT)),
                STAFF, F_ATTEMPT, RESULT_STATUSES, this::integrity));
        add(new ReportDef("payments", "Payments", "Sales (for a creator) or purchases (for a buyer); the platform admin sees all.", List.of(
                ReportColumn.of("date", "Date", Type.DATETIME), ReportColumn.text("reference", "Reference"), ReportColumn.text("quiz", "Quiz"), ReportColumn.text("buyer", "Buyer"),
                ReportColumn.text("seller", "Seller"), ReportColumn.text("gateway", "Gateway"), ReportColumn.text("status", "Status"), ReportColumn.text("currency", "Currency"),
                ReportColumn.of("amount", "Amount", Type.MONEY), ReportColumn.of("commission", "Commission", Type.MONEY), ReportColumn.of("sellerAmount", "Seller amount", Type.MONEY),
                ReportColumn.of("refunded", "Refunded", Type.MONEY)),
                EnumSet.of(Kind.ADMIN, Kind.CREATOR, Kind.STUDENT), Set.of("from", "to", "organisationId", "quizId", "categoryId", "status", "studentId", "gateway"),
                Set.of("CREATED", "PENDING", "PAID", "FAILED", "CANCELLED", "PARTIALLY_REFUNDED", "REFUNDED"), this::payments));
        add(new ReportDef("earnings", "Creator earnings", "One row per sale: gross, platform commission and the creator's net.", List.of(
                ReportColumn.of("date", "Date", Type.DATETIME), ReportColumn.text("reference", "Reference"), ReportColumn.text("seller", "Creator"), ReportColumn.text("quiz", "Quiz"),
                ReportColumn.text("gateway", "Gateway"), ReportColumn.of("gross", "Gross", Type.MONEY), ReportColumn.of("commission", "Commission", Type.MONEY),
                ReportColumn.of("net", "Net", Type.MONEY), ReportColumn.of("refunded", "Refunded", Type.MONEY), ReportColumn.text("status", "Status")),
                EnumSet.of(Kind.ADMIN, Kind.CREATOR), Set.of("from", "to", "organisationId", "quizId", "categoryId", "status", "gateway", "studentId"),
                Set.of("HELD", "PENDING", "AVAILABLE", "PAID_OUT", "REVERSED"), this::earnings));
        add(new ReportDef("learning-content", "Learning content", "Tutorials, blogs and PDF notes with their views and downloads.", List.of(
                ReportColumn.text("title", "Title"), ReportColumn.text("kind", "Type"), ReportColumn.text("visibility", "Visibility"), ReportColumn.text("status", "Status"),
                ReportColumn.text("owner", "Owner"), ReportColumn.text("author", "Author"), ReportColumn.text("category", "Subject"), ReportColumn.of("views", "Views", Type.INT),
                ReportColumn.of("downloads", "Downloads", Type.INT), ReportColumn.of("published", "Published", Type.DATE), ReportColumn.of("created", "Created", Type.DATE)),
                STAFF, Set.of("from", "to", "organisationId", "departmentId", "teacherId", "categoryId", "status"),
                Set.of("DRAFT", "IN_REVIEW", "PUBLISHED", "REJECTED", "UNPUBLISHED", "ARCHIVED", "TAKEN_DOWN"), this::learning));
        add(new ReportDef("users", "Users", "Every account with its platform roles and college memberships.", List.of(
                ReportColumn.text("name", "Name"), ReportColumn.text("username", "Username"), ReportColumn.text("email", "Email"), ReportColumn.text("active", "Active"),
                ReportColumn.text("verified", "Email confirmed"), ReportColumn.text("roles", "Platform roles"), ReportColumn.text("memberships", "Colleges and roles"),
                ReportColumn.of("joined", "Joined", Type.DATE)),
                EnumSet.of(Kind.ADMIN), Set.of("from", "to", "organisationId", "departmentId", "status"), Set.of("ACTIVE", "SUSPENDED"), this::users));
        add(new ReportDef("emails", "Emails sent", "The email log: who was written to, which template and what happened.", List.of(
                ReportColumn.of("created", "Created", Type.DATETIME), ReportColumn.text("to", "To"), ReportColumn.text("template", "Template"), ReportColumn.text("subject", "Subject"),
                ReportColumn.text("status", "Status"), ReportColumn.of("attempts", "Attempts", Type.INT), ReportColumn.text("provider", "Provider"),
                ReportColumn.of("sent", "Sent", Type.DATETIME), ReportColumn.text("error", "Last error")),
                EnumSet.of(Kind.ADMIN), Set.of("from", "to", "organisationId", "status"),
                Set.of("QUEUED", "SENDING", "RETRYING", "SENT", "FAILED", "CANCELLED", "SKIPPED_PREFERENCE"), this::emails));
    }

    private void add(ReportDef d) {
        defs.put(d.key(), d);
    }

    public List<ReportDef> all() {
        return List.copyOf(defs.values());
    }

    /** The reports this kind of caller may run. */
    public List<ReportDef> availableTo(ReportScope scope) {
        return defs.values().stream().filter(d -> d.allowed().contains(scope.kind())).toList();
    }

    /** 404 for an unknown key, 403 REPORT_NOT_ALLOWED for a report the caller's role may not run. */
    public ReportDef require(String key, ReportScope scope) {
        ReportDef d = key == null ? null : defs.get(key);
        if (d == null) throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "No such report");
        if (!d.allowed().contains(scope.kind())) throw new ApiException(HttpStatus.FORBIDDEN, "REPORT_NOT_ALLOWED", "Your role cannot run this report.");
        return d;
    }

    /**
     * Checks the filters against the caller: a college admin, teacher or creator may only name their own organisation (anything else is
     * 403 FILTER_NOT_ALLOWED); status must be one the report knows.
     */
    public void checkFilters(ReportDef def, ReportScope scope, ReportFilters f) {
        if (f.organisationId() != null && scope.organisationBound() && !f.organisationId().equals(scope.organisationId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FILTER_NOT_ALLOWED", "You can only report on your own college.");
        }
        if (f.status() != null && def.usesFilter("status") && !def.statuses().contains(f.status())) {
            throw new FieldValidationException("status", "Use one of " + String.join(", ", new java.util.TreeSet<>(def.statuses())));
        }
        if (f.gateway() != null && def.usesFilter("gateway") && !Set.of("STRIPE", "DEMO").contains(f.gateway())) {
            throw new FieldValidationException("gateway", "Use STRIPE or DEMO");
        }
    }

    // ================================================================ attempts

    static String name(String alias) {
        return "coalesce(nullif(trim(coalesce(" + alias + ".first_name, '') || ' ' || coalesce(" + alias + ".last_name, '')), ''), " + alias + ".username)";
    }

    private static Timestamp ts(java.time.Instant at) {
        return Timestamp.from(at);
    }

    /** The scope of an attempt query (the first thing every attempt report applies). */
    static void attemptScope(ReportScope s, Sql w) {
        switch (s.kind()) {
            case ADMIN -> {
            }
            case COLLEGE_ADMIN, CREATOR -> w.and("a.organisation_id = ?", s.organisationId());
            case TEACHER -> {
                w.and("a.organisation_id = ?", s.organisationId());
                if (s.departmentIds().isEmpty()) {
                    w.and("false");
                } else {
                    List<Object> args = new ArrayList<>();
                    args.add(s.organisationId());
                    args.addAll(s.departmentIds());
                    String marks = String.join(", ", java.util.Collections.nCopies(s.departmentIds().size(), "?"));
                    w.and("a.user_id in (select m.user_id from membership m join membership_department md on md.membership_id = m.id "
                            + "where m.organisation_id = ? and m.role = 'STUDENT' and md.department_id in (" + marks + "))", args.toArray());
                }
            }
            case STUDENT -> w.and("a.user_id = ?", s.userId()).and("a.status = 'PUBLISHED'");
        }
    }

    /** The status condition: a student only ever sees PUBLISHED; staff get the status asked for, else the given defaults. */
    private static void attemptStatus(ReportScope s, ReportFilters f, Sql w, Set<String> supported, String defaults) {
        if (s.kind() == Kind.STUDENT) return;
        if (supported.contains("status") && f.status() != null) w.and("a.status = ?", f.status());
        else w.and("a.status in (" + defaults + ")");
    }

    /** The shared filters of every attempt report; {@code department} is off where the query handles departments itself. */
    private static void attemptFilters(ReportScope s, ReportFilters f, Sql w, Set<String> supported, boolean department) {
        if (supported.contains("from") && f.from() != null) w.and("a.started_at >= ?", ts(f.fromInstant()));
        if (supported.contains("to") && f.to() != null) w.and("a.started_at < ?", ts(f.toExclusive()));
        if (supported.contains("organisationId") && f.organisationId() != null) w.and("a.organisation_id = ?", f.organisationId());
        if (department && supported.contains("departmentId") && f.departmentId() != null) {
            w.and("exists (select 1 from membership m join membership_department md on md.membership_id = m.id where m.user_id = a.user_id "
                    + "and m.organisation_id = a.organisation_id and m.role = 'STUDENT' and md.department_id = ?)", f.departmentId());
        }
        if (supported.contains("teacherId") && f.teacherId() != null) w.and("q.created_by = ?", f.teacherId());
        if (supported.contains("quizId") && f.quizId() != null) w.and("a.quiz_id = ?", f.quizId());
        if (supported.contains("categoryId") && f.categoryId() != null) {
            w.and("(q.category_cat_id = ? or q.category_cat_id in (select c.cat_id from categories c where c.parent_id = ?))", f.categoryId(), f.categoryId());
        }
        if (supported.contains("studentId") && f.studentId() != null && s.kind() != Kind.STUDENT) w.and("a.user_id = ?", f.studentId());
    }

    private Built results(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        attemptScope(s, w);
        attemptStatus(s, f, w, F_ATTEMPT, "'EVALUATED', 'PUBLISHED'");
        attemptFilters(s, f, w, F_ATTEMPT, true);
        String grade = s.kind() == Kind.STUDENT ? "case when q.show_grades then a.grade end" : "a.grade";
        String select = "coalesce(a.submitted_at, a.started_at)" + IST_TZ + ", o.name, q.title, " + NAME_U + ", u.username, " + REG_NO + ", " + DEPARTMENTS + ", "
                + "a.attempt_no, a.score, a.max_score, " + PCT + ", " + grade + ", "
                + "case when a.passed is true then 'Passed' when a.passed is false then 'Failed' else '' end, a.status, round(a.time_taken_seconds / 60.0, 1)";
        return new Built("a.id", select, ATTEMPT_FROM, w.where(), null, w.args());
    }

    private Built byQuiz(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        attemptScope(s, w);
        attemptStatus(s, f, w, F_ATTEMPT, "'SUBMITTED', 'EVALUATED', 'PUBLISHED'");
        attemptFilters(s, f, w, F_ATTEMPT, true);
        String select = "q.title, o.name, coalesce(c.title, ''), count(*) filter (where " + FINAL + "), count(distinct a.user_id), "
                + "round(avg(" + PCT + ") filter (where " + FINAL + "), 2), round(max(" + PCT + ") filter (where " + FINAL + "), 2), "
                + "round(min(" + PCT + ") filter (where " + FINAL + "), 2), " + PASS_RATE + ", count(*) filter (where a.status = 'SUBMITTED')";
        return new Built("q.quiz_id", select, ATTEMPT_FROM + " left join categories c on c.cat_id = q.category_cat_id", w.where(),
                "q.quiz_id, q.title, o.name, c.title", w.args(),
                // platform-wide the database can walk the quiz ids in order and stop early; in one college it must pick them by one hash aggregate
                s.kind() == Kind.ADMIN ? null : new ReportDef.KeyPage("a.quiz_id", "quiz_attempt a join quizzes q on q.quiz_id = a.quiz_id", null));
    }

    private Built byDepartment(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        switch (s.kind()) {
            case ADMIN -> {
            }
            case COLLEGE_ADMIN -> w.and("d.organisation_id = ?", s.organisationId());
            case TEACHER -> {
                w.and("d.organisation_id = ?", s.organisationId());
                w.in("d.id", s.departmentIds());
            }
            default -> w.and("false");
        }
        attemptStatus(s, f, w, F_ATTEMPT, "'SUBMITTED', 'EVALUATED', 'PUBLISHED'");
        attemptFilters(s, f, w, F_ATTEMPT, false);
        if (f.departmentId() != null) w.and("d.id = ?", f.departmentId());
        String from = "department d join organisation o on o.id = d.organisation_id "
                + "join membership m on m.organisation_id = d.organisation_id and m.role = 'STUDENT' "
                + "join membership_department md on md.membership_id = m.id and md.department_id = d.id "
                + "join quiz_attempt a on a.user_id = m.user_id and a.organisation_id = d.organisation_id "
                + "join quizzes q on q.quiz_id = a.quiz_id join users u on u.user_id = a.user_id";
        String select = "o.name, d.name, count(distinct a.user_id), count(*) filter (where " + FINAL + "), "
                + "round(avg(" + PCT + ") filter (where " + FINAL + "), 2), " + PASS_RATE;
        return new Built("d.id", select, from, w.where(), "d.id, d.name, o.name", w.args(), new ReportDef.KeyPage("d.id",
                "department d join membership m on m.organisation_id = d.organisation_id and m.role = 'STUDENT' "
                        + "join membership_department md on md.membership_id = m.id and md.department_id = d.id "
                        + "join quiz_attempt a on a.user_id = m.user_id and a.organisation_id = d.organisation_id join quizzes q on q.quiz_id = a.quiz_id", "department"));
    }

    private Built byTeacher(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        attemptScope(s, w);
        if (s.kind() == Kind.TEACHER) w.and("q.created_by = ?", s.userId());
        attemptStatus(s, f, w, F_ATTEMPT, "'SUBMITTED', 'EVALUATED', 'PUBLISHED'");
        attemptFilters(s, f, w, F_ATTEMPT, true);
        String select = name("t") + ", string_agg(distinct o.name, ', '), count(distinct q.quiz_id), count(*) filter (where " + FINAL + "), count(distinct a.user_id), "
                + "round(avg(" + PCT + ") filter (where " + FINAL + "), 2), " + PASS_RATE;
        String from = ATTEMPT_FROM + " join users t on t.user_id = q.created_by";
        return new Built("t.user_id", select, from, w.where(), "t.user_id, t.first_name, t.last_name, t.username", w.args(),
                s.kind() == Kind.ADMIN ? new ReportDef.KeyPage("q.created_by", "quiz_attempt a", "quizzes q", "a.quiz_id = q.quiz_id")
                        : new ReportDef.KeyPage("q.created_by", "quiz_attempt a join quizzes q on q.quiz_id = a.quiz_id", null));
    }

    private Built studentHistory(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        attemptScope(s, w);
        if (s.kind() != Kind.STUDENT) w.and(FINAL);
        attemptFilters(s, f, w, F_HISTORY, true);
        String select = NAME_U + ", u.username, string_agg(distinct o.name, ', '), count(distinct a.quiz_id), count(*), round(avg(" + PCT + "), 2), round(max(" + PCT + "), 2), "
                + "(array_agg(" + PCT + " order by a.id desc))[1], " + PASS_RATE + ", (max(coalesce(a.submitted_at, a.started_at))" + IST_TZ + ")::date";
        return new Built("u.user_id", select, ATTEMPT_FROM, w.where(), "u.user_id, u.first_name, u.last_name, u.username", w.args());
    }

    private Built integrity(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        attemptScope(s, w);
        attemptStatus(s, f, w, F_ATTEMPT, "'SUBMITTED', 'EVALUATED', 'PUBLISHED'");
        attemptFilters(s, f, w, F_ATTEMPT, true);
        String select = "coalesce(a.submitted_at, a.started_at)" + IST_TZ + ", o.name, q.title, " + NAME_U + ", a.attempt_no, a.status, a.event_count, a.integrity_count, "
                + "ev.tab_hidden, ev.fs_exit, ev.clip, ev.leave_page";
        String from = ATTEMPT_FROM + " left join lateral (select count(*) filter (where e.type = 'TAB_HIDDEN') as tab_hidden, "
                + "count(*) filter (where e.type = 'FULLSCREEN_EXIT') as fs_exit, "
                + "count(*) filter (where e.type in ('COPY_BLOCKED', 'PASTE_BLOCKED', 'CUT_BLOCKED')) as clip, "
                + "count(*) filter (where e.type = 'LEAVE_PAGE') as leave_page from attempt_event e where e.attempt_id = a.id) ev on true";
        return new Built("a.id", select, from, w.where(), null, w.args());
    }

    // ================================================================ money

    private Built payments(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        switch (s.kind()) {
            case ADMIN -> {
            }
            case CREATOR -> w.and("p.seller_user_id = ?", s.userId());
            case STUDENT -> w.and("p.user_id = ?", s.userId());
            default -> w.and("false");
        }
        if (f.from() != null) w.and("p.created_at >= ?", ts(f.fromInstant()));
        if (f.to() != null) w.and("p.created_at < ?", ts(f.toExclusive()));
        if (f.organisationId() != null) w.and("q.owner_organisation_id = ?", f.organisationId());
        if (f.quizId() != null) w.and("p.quiz_id = ?", f.quizId());
        if (f.categoryId() != null) w.and("(q.category_cat_id = ? or q.category_cat_id in (select c.cat_id from categories c where c.parent_id = ?))", f.categoryId(), f.categoryId());
        if (f.status() != null) w.and("p.status = ?", f.status());
        if (f.studentId() != null && s.kind() != Kind.STUDENT) w.and("p.user_id = ?", f.studentId());
        if (f.gateway() != null) w.and("p.gateway = ?", f.gateway());
        String buyer = s.kind() == Kind.CREATOR ? "coalesce(nullif(trim(u.first_name), ''), u.username)" : NAME_U;
        String select = "coalesce(p.paid_at, p.created_at)" + IST_TZ + ", p.public_ref, q.title, " + buyer + ", coalesce(" + name("sl") + ", 'Platform'), p.gateway, p.status, p.currency, "
                + "p.amount_paise, p.commission_paise, p.seller_amount_paise, p.refunded_paise";
        String from = "payment p join quizzes q on q.quiz_id = p.quiz_id join users u on u.user_id = p.user_id left join users sl on sl.user_id = p.seller_user_id";
        return new Built("p.id", select, from, w.where(), null, w.args());
    }

    private Built earnings(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        switch (s.kind()) {
            case ADMIN -> {
            }
            case CREATOR -> w.and("e.seller_user_id = ?", s.userId());
            default -> w.and("false");
        }
        if (f.from() != null) w.and("e.created_at >= ?", ts(f.fromInstant()));
        if (f.to() != null) w.and("e.created_at < ?", ts(f.toExclusive()));
        if (f.organisationId() != null) w.and("q.owner_organisation_id = ?", f.organisationId());
        if (f.quizId() != null) w.and("p.quiz_id = ?", f.quizId());
        if (f.categoryId() != null) w.and("(q.category_cat_id = ? or q.category_cat_id in (select c.cat_id from categories c where c.parent_id = ?))", f.categoryId(), f.categoryId());
        if (f.status() != null) w.and("e.status = ?", f.status());
        if (f.gateway() != null) w.and("p.gateway = ?", f.gateway());
        if (f.studentId() != null) w.and("p.user_id = ?", f.studentId());
        String select = "coalesce(p.paid_at, e.created_at)" + IST_TZ + ", p.public_ref, " + name("sl") + ", q.title, p.gateway, e.gross_paise, e.commission_paise, e.net_paise, e.refunded_paise, e.status";
        String from = "creator_earning e join payment p on p.id = e.payment_id join quizzes q on q.quiz_id = p.quiz_id join users sl on sl.user_id = e.seller_user_id";
        return new Built("e.id", select, from, w.where(), null, w.args());
    }

    // ================================================================ learning, users, emails

    private Built learning(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        switch (s.kind()) {
            case ADMIN -> {
            }
            case COLLEGE_ADMIN, CREATOR -> w.and("i.organisation_id = ?", s.organisationId());
            case TEACHER -> w.and("i.organisation_id = ?", s.organisationId()).and("i.author_user_id = ?", s.userId());
            default -> w.and("false");
        }
        if (f.from() != null) w.and("i.created_at >= ?", ts(f.fromInstant()));
        if (f.to() != null) w.and("i.created_at < ?", ts(f.toExclusive()));
        if (f.organisationId() != null) w.and("i.organisation_id = ?", f.organisationId());
        if (f.departmentId() != null) w.and("exists (select 1 from learning_item_department x where x.item_id = i.id and x.department_id = ?)", f.departmentId());
        if (f.teacherId() != null) w.and("i.author_user_id = ?", f.teacherId());
        if (f.categoryId() != null) w.and("(i.category_id = ? or i.category_id in (select c.cat_id from categories c where c.parent_id = ?))", f.categoryId(), f.categoryId());
        if (f.status() != null) w.and("i.status = ?", f.status());
        String select = "i.title, i.kind, i.visibility, i.status, o.name, " + name("au") + ", coalesce(c.title, ''), i.view_count, i.download_count, "
                + "(i.published_at" + IST_TZ + ")::date, (i.created_at" + IST_TZ + ")::date";
        String from = "learning_item i join organisation o on o.id = i.organisation_id join users au on au.user_id = i.author_user_id left join categories c on c.cat_id = i.category_id";
        return new Built("i.id", select, from, w.where(), null, w.args());
    }

    private Built users(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        if (s.kind() != Kind.ADMIN) w.and("false");
        if (f.from() != null) w.and("u.created_at >= ?", ts(f.fromInstant()));
        if (f.to() != null) w.and("u.created_at < ?", ts(f.toExclusive()));
        if ("ACTIVE".equals(f.status())) w.and("u.is_active");
        if ("SUSPENDED".equals(f.status())) w.and("not u.is_active");
        if (f.organisationId() != null) w.and("exists (select 1 from membership m where m.user_id = u.user_id and m.organisation_id = ? and m.status = 'ACTIVE')", f.organisationId());
        if (f.departmentId() != null) {
            w.and("exists (select 1 from membership m join membership_department md on md.membership_id = m.id where m.user_id = u.user_id and md.department_id = ?)", f.departmentId());
        }
        String select = NAME_U + ", u.username, coalesce(u.email, ''), case when u.is_active then 'Yes' else 'No' end, case when u.email_verified_at is not null then 'Yes' else 'No' end, "
                + "coalesce((select string_agg(ur.role_id, ', ' order by ur.role_id) from user_role ur where ur.user_id = u.user_id), ''), "
                + "coalesce((select string_agg(o.name || ' (' || m.role || ')', ', ' order by o.name) from membership m join organisation o on o.id = m.organisation_id "
                + "where m.user_id = u.user_id and m.status = 'ACTIVE'), ''), (u.created_at" + IST_TZ + ")::date";
        return new Built("u.user_id", select, "users u", w.where(), null, w.args());
    }

    private Built emails(ReportScope s, ReportFilters f) {
        Sql w = new Sql();
        if (s.kind() != Kind.ADMIN) w.and("false");
        if (f.from() != null) w.and("e.created_at >= ?", ts(f.fromInstant()));
        if (f.to() != null) w.and("e.created_at < ?", ts(f.toExclusive()));
        if (f.organisationId() != null) w.and("e.organisation_id = ?", f.organisationId());
        if (f.status() != null) w.and("e.status = ?", f.status());
        String select = "e.created_at" + IST_TZ + ", e.to_address, e.template, e.subject, e.status, e.attempts, coalesce(e.provider_used, ''), e.sent_at" + IST_TZ
                + ", coalesce(left(e.last_error, 200), '')";
        return new Built("e.id", select, "email_outbox e", w.where(), null, w.args());
    }
}
