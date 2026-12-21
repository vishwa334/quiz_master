package com.project.quizmasterbackend.reports;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The pick lists behind the report filters (college, department, teacher, quiz, student), with search. Each list is scoped exactly like the
 * reports of the caller (the scope comes from the token and the database, never from a parameter): the platform admin sees everything, a college
 * admin their college, a teacher their own departments and the quizzes they wrote or that are assigned to those departments, a creator their own
 * workspace and quizzes, a student only what is in their own published results (departments and teachers are closed to them). An
 * {@code organisationId} parameter can only narrow that further. Pages are cursor pages by id, newest first, at most 20 rows; searching for
 * people (teachers, students) needs at least two characters. Draft quizzes are left out: nothing can be reported on them.
 */
@Service
public class ReportLookups {

    public static final int MAX_LIMIT = 20;
    public static final int MIN_PEOPLE_QUERY = 2;

    /** One choice in a pick list: the id to filter by, what to show, and a second line to tell two of the same name apart. */
    public record Item(long id, String label, String detail) {
    }

    private final JdbcTemplate jdbc;
    private final ReportScopes scopes;

    public ReportLookups(JdbcTemplate jdbc, ReportScopes scopes) {
        this.jdbc = jdbc;
        this.scopes = scopes;
    }

    @Transactional(readOnly = true)
    public CursorPage<Item> organisations(String q, Long cursor, Integer limit) {
        ReportScope s = scopes.current();
        int n = limit(limit);
        Sql w = new Sql();
        switch (s.kind()) {
            case ADMIN -> w.and("o.status in ('ACTIVE', 'SUSPENDED')");
            case COLLEGE_ADMIN, TEACHER, CREATOR -> w.and("o.id = ?", s.organisationId());
            case STUDENT -> w.and("o.id in (select a.organisation_id from quiz_attempt a where a.user_id = ? and a.status = 'PUBLISHED')", s.userId());
        }
        contains(w, "o.name", q);
        return run("select o.id, o.name, case o.type when 'COLLEGE' then 'College' else 'Creator' end from organisation o", "o.id", w, cursor, n);
    }

    @Transactional(readOnly = true)
    public CursorPage<Item> departments(String q, Long organisationId, Long cursor, Integer limit) {
        ReportScope s = scopes.current();
        int n = limit(limit);
        checkOrganisation(s, organisationId);
        Sql w = new Sql();
        switch (s.kind()) {
            case ADMIN -> {
            }
            case COLLEGE_ADMIN -> w.and("d.organisation_id = ?", s.organisationId());
            case TEACHER -> w.and("d.organisation_id = ?", s.organisationId()).in("d.id", s.departmentIds());
            case CREATOR -> w.and("false"); // a creator workspace has no departments
            case STUDENT -> throw notAllowed();
        }
        if (organisationId != null) w.and("d.organisation_id = ?", organisationId);
        contains(w, "d.name", q);
        return run("select d.id, d.name, o.name from department d join organisation o on o.id = d.organisation_id", "d.id", w, cursor, n);
    }

    /** The people who wrote quizzes the caller may report on. */
    @Transactional(readOnly = true)
    public CursorPage<Item> teachers(String q, Long organisationId, Long cursor, Integer limit) {
        ReportScope s = scopes.current();
        int n = limit(limit);
        String text = peopleQuery(q);
        checkOrganisation(s, organisationId);
        if (s.kind() == ReportScope.Kind.STUDENT) throw notAllowed();
        Long org = s.organisationBound() ? s.organisationId() : organisationId;
        Sql w = new Sql();
        if (org == null) w.and("exists (select 1 from quizzes q where q.created_by = u.user_id)");
        else w.and("exists (select 1 from quizzes q where q.created_by = u.user_id and q.owner_organisation_id = ?)", org);
        person(w, text, null);
        return run("select u.user_id, " + ReportCatalog.name("u") + ", u.username from users u", "u.user_id", w, cursor, n);
    }

    @Transactional(readOnly = true)
    public CursorPage<Item> quizzes(String q, Long organisationId, Long cursor, Integer limit) {
        ReportScope s = scopes.current();
        int n = limit(limit);
        checkOrganisation(s, organisationId);
        Sql w = new Sql();
        w.and("q.status <> 'DRAFT'");
        switch (s.kind()) {
            case ADMIN -> {
            }
            case COLLEGE_ADMIN, CREATOR -> w.and("q.owner_organisation_id = ?", s.organisationId());
            case TEACHER -> {
                w.and("q.owner_organisation_id = ?", s.organisationId());
                List<Object> args = new ArrayList<>();
                args.add(s.userId());
                args.addAll(s.departmentIds());
                String marks = s.departmentIds().isEmpty() ? "null" : String.join(", ", java.util.Collections.nCopies(s.departmentIds().size(), "?"));
                w.and("(q.created_by = ? or exists (select 1 from quiz_assignment qa where qa.quiz_id = q.quiz_id and qa.department_id in (" + marks + ")))", args.toArray());
            }
            case STUDENT -> w.and("(exists (select 1 from quiz_attempt a where a.quiz_id = q.quiz_id and a.user_id = ? and a.status = 'PUBLISHED') "
                    + "or exists (select 1 from payment p where p.quiz_id = q.quiz_id and p.user_id = ?))", s.userId(), s.userId());
        }
        if (organisationId != null) w.and("q.owner_organisation_id = ?", organisationId);
        contains(w, "q.title", q);
        return run("select q.quiz_id, q.title, o.name from quizzes q join organisation o on o.id = q.owner_organisation_id", "q.quiz_id", w, cursor, n);
    }

    /** The people with attempts in the caller's report scope (the same rows the reports read), found by name, username or registration number. */
    @Transactional(readOnly = true)
    public CursorPage<Item> students(String q, Long organisationId, Long cursor, Integer limit) {
        ReportScope s = scopes.current();
        int n = limit(limit);
        String text = peopleQuery(q);
        checkOrganisation(s, organisationId);
        Sql attempts = new Sql();
        ReportCatalog.attemptScope(s, attempts);
        if (organisationId != null) attempts.and("a.organisation_id = ?", organisationId);
        Sql w = new Sql();
        w.and("exists (select 1 from quiz_attempt a where a.user_id = u.user_id and " + attempts.where() + ")", attempts.args().toArray());
        Long org = s.organisationBound() ? s.organisationId() : organisationId;
        person(w, text, org);
        String reg = org == null ? "" : ", (select m.registration_no from membership m where m.user_id = u.user_id and m.organisation_id = ? and m.role = 'STUDENT' limit 1)";
        String select = "select u.user_id, " + ReportCatalog.name("u") + ", u.username" + reg + " from users u";
        return runWithArgs(select, org == null ? List.of() : List.of(org), "u.user_id", w, cursor, n, org != null);
    }

    // ---------------------------------------------------------------- pieces

    private CursorPage<Item> run(String select, String idColumn, Sql w, Long cursor, int limit) {
        return runWithArgs(select, List.of(), idColumn, w, cursor, limit, false);
    }

    /** {@code selectArgs} are the parameters inside the select list; {@code registration} says the fourth column is a registration number to append. */
    private CursorPage<Item> runWithArgs(String select, List<Object> selectArgs, String idColumn, Sql w, Long cursor, int limit, boolean registration) {
        List<Object> args = new ArrayList<>(selectArgs);
        args.addAll(w.args());
        String sql = select + " where " + w.where() + (cursor == null ? "" : " and " + idColumn + " < ?") + " order by " + idColumn + " desc limit ?";
        if (cursor != null) args.add(cursor);
        args.add(limit + 1);
        List<Item> rows = jdbc.query(sql, (rs, i) -> {
            String detail = rs.getString(3);
            if (registration) {
                String reg = rs.getString(4);
                if (reg != null && !reg.isBlank()) detail = detail + " \u00b7 " + reg;
            }
            return new Item(rs.getLong(1), rs.getString(2), detail);
        }, args.toArray());
        boolean more = rows.size() > limit;
        List<Item> page = more ? new ArrayList<>(rows.subList(0, limit)) : rows;
        return new CursorPage<>(page, more ? page.get(page.size() - 1).id() : null);
    }

    /** A search in the name of the thing: every character of the text is taken literally (% and _ do not act as wildcards). */
    private static void contains(Sql w, String column, String q) {
        String text = q == null ? "" : q.trim();
        if (text.isEmpty()) return;
        w.and("lower(" + column + ") like ? escape '\\'", pattern(text));
    }

    /** A person matches by name, username or (in a college) registration number. */
    private static void person(Sql w, String text, Long organisationId) {
        String p = pattern(text);
        List<Object> args = new ArrayList<>(List.of(p, p, p));
        if (organisationId != null) args.add(organisationId);
        w.and("(lower(coalesce(u.first_name, '') || ' ' || coalesce(u.last_name, '')) like ? escape '\\' or lower(u.username) like ? escape '\\' "
                + "or exists (select 1 from membership m where m.user_id = u.user_id and m.role = 'STUDENT' and lower(m.registration_no) like ? escape '\\'"
                + (organisationId == null ? "" : " and m.organisation_id = ?") + "))", args.toArray());
    }

    private static String pattern(String text) {
        String lower = text.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + lower + "%";
    }

    private static String peopleQuery(String q) {
        String text = q == null ? "" : q.trim();
        if (text.codePointCount(0, text.length()) < MIN_PEOPLE_QUERY) {
            throw new FieldValidationException("q", "Type at least " + MIN_PEOPLE_QUERY + " characters to search for a person");
        }
        return text;
    }

    private static int limit(Integer requested) {
        if (requested == null) return MAX_LIMIT;
        if (requested < 1 || requested > MAX_LIMIT) throw new IllegalArgumentException("limit must be 1-" + MAX_LIMIT);
        return requested;
    }

    /** The same rule as the reports: a person bound to one organisation can only name that organisation. */
    private static void checkOrganisation(ReportScope s, Long organisationId) {
        if (organisationId != null && s.organisationBound() && !organisationId.equals(s.organisationId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FILTER_NOT_ALLOWED", "You can only report on your own college.");
        }
    }

    private static ApiException notAllowed() {
        return new ApiException(HttpStatus.FORBIDDEN, "LOOKUP_NOT_ALLOWED", "Your role cannot pick from this list.");
    }
}
