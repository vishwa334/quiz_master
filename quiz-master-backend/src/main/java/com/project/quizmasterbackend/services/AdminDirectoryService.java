package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.support.SpecSupport;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Platform admin, read only: every department, teacher and student of every college in one place, with the college and departments on each
 * row (the screens link to the college's detail page). Cursor lists, newest first; the numbers and names of a whole page come from a
 * fixed number of queries, never one per row.
 */
@Service
public class AdminDirectoryService {

    public record DepartmentRow(long id, String name, String status, long organisationId, String organisationName, long teachers, long students, Instant createdAt) {
    }

    public record DepartmentRef(long id, String name) {
    }

    public record PersonRow(long membershipId, long userId, String name, String username, String email, String role, String status,
                            String registrationNo, long organisationId, String organisationName, List<DepartmentRef> departments, Instant createdAt) {
    }

    private final JdbcTemplate jdbc;

    public AdminDirectoryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public CursorPage<DepartmentRow> departments(Long organisationId, String q, Long cursor, int limit) {
        StringBuilder sql = new StringBuilder("select d.id, d.name, d.status, d.organisation_id, o.name as org_name, d.created_at, "
                + "(select count(*) from membership_department md join membership m on m.id = md.membership_id "
                + " where md.department_id = d.id and m.role = 'TEACHER' and m.status = 'ACTIVE') as teachers, "
                + "(select count(*) from membership_department md join membership m on m.id = md.membership_id "
                + " where md.department_id = d.id and m.role = 'STUDENT' and m.status = 'ACTIVE') as students "
                + "from department d join organisation o on o.id = d.organisation_id where 1 = 1");
        List<Object> args = new ArrayList<>();
        if (organisationId != null) {
            sql.append(" and d.organisation_id = ?");
            args.add(organisationId);
        }
        if (SpecSupport.hasText(q)) {
            sql.append(" and (lower(d.name) like ? escape '\\' or lower(o.name) like ? escape '\\')");
            String like = SpecSupport.containsPattern(q);
            args.add(like);
            args.add(like);
        }
        if (cursor != null) {
            sql.append(" and d.id < ?");
            args.add(cursor);
        }
        sql.append(" order by d.id desc limit ?");
        args.add(limit + 1);
        List<DepartmentRow> rows = jdbc.query(sql.toString(), (rs, i) -> new DepartmentRow(rs.getLong("id"), rs.getString("name"), rs.getString("status"),
                rs.getLong("organisation_id"), rs.getString("org_name"), rs.getLong("teachers"), rs.getLong("students"),
                rs.getTimestamp("created_at").toInstant()), args.toArray());
        boolean more = rows.size() > limit;
        List<DepartmentRow> page = more ? rows.subList(0, limit) : rows;
        return new CursorPage<>(List.copyOf(page), more ? page.get(page.size() - 1).id() : null);
    }

    @Transactional(readOnly = true)
    public CursorPage<PersonRow> people(String role, Long organisationId, Long departmentId, String q, String status, Long cursor, int limit) {
        StringBuilder sql = new StringBuilder("select m.id, m.user_id, trim(coalesce(u.first_name, '') || ' ' || coalesce(u.last_name, '')) as full_name, u.username, u.email, "
                + "m.role, m.status, m.registration_no, m.organisation_id, o.name as org_name, m.created_at "
                + "from membership m join users u on u.user_id = m.user_id join organisation o on o.id = m.organisation_id where m.role = ?");
        List<Object> args = new ArrayList<>();
        args.add(role);
        if (organisationId != null) {
            sql.append(" and m.organisation_id = ?");
            args.add(organisationId);
        }
        if (departmentId != null) {
            sql.append(" and exists (select 1 from membership_department md where md.membership_id = m.id and md.department_id = ?)");
            args.add(departmentId);
        }
        if (SpecSupport.hasText(status)) {
            sql.append(" and m.status = ?");
            args.add(MembershipStatus.valueOf(status.trim().toUpperCase(java.util.Locale.ROOT)).name());
        }
        if (SpecSupport.hasText(q)) {
            // two sets joined by union instead of one OR over two tables: each set can use its own trigram indexes (V19)
            sql.append(" and m.id in (select m3.id from membership m3 join users u3 on u3.user_id = m3.user_id where lower(u3.username) like ? escape '\\' "
                    + "or lower(u3.email) like ? escape '\\' or lower(coalesce(u3.first_name, '') || ' ' || coalesce(u3.last_name, '')) like ? escape '\\' "
                    + "union select m4.id from membership m4 where lower(m4.registration_no) like ? escape '\\')");
            String like = SpecSupport.containsPattern(q);
            for (int i = 0; i < 4; i++) args.add(like);
        }
        if (cursor != null) {
            sql.append(" and m.id < ?");
            args.add(cursor);
        }
        sql.append(" order by m.id desc limit ?");
        args.add(limit + 1);
        record Raw(long id, long userId, String name, String username, String email, String role, String status, String reg, long orgId, String orgName, Instant created) {
        }
        List<Raw> raw = jdbc.query(sql.toString(), (rs, i) -> new Raw(rs.getLong("id"), rs.getLong("user_id"), rs.getString("full_name"), rs.getString("username"),
                rs.getString("email"), rs.getString("role"), rs.getString("status"), rs.getString("registration_no"), rs.getLong("organisation_id"),
                rs.getString("org_name"), rs.getTimestamp("created_at").toInstant()), args.toArray());
        boolean more = raw.size() > limit;
        List<Raw> pageRows = more ? raw.subList(0, limit) : raw;
        Map<Long, List<DepartmentRef>> depts = new HashMap<>();
        if (!pageRows.isEmpty()) {
            String marks = String.join(",", java.util.Collections.nCopies(pageRows.size(), "?"));
            jdbc.query("select md.membership_id, d.id, d.name from membership_department md join department d on d.id = md.department_id "
                    + "where md.membership_id in (" + marks + ") order by d.name", rs -> {
                depts.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(new DepartmentRef(rs.getLong(2), rs.getString(3)));
            }, pageRows.stream().map(Raw::id).toArray());
        }
        List<PersonRow> out = new ArrayList<>(pageRows.size());
        for (Raw r : pageRows) {
            String name = r.name() == null || r.name().isBlank() ? r.username() : r.name();
            out.add(new PersonRow(r.id(), r.userId(), name, r.username(), r.email(), r.role(), r.status(), r.reg(), r.orgId(), r.orgName(),
                    depts.getOrDefault(r.id(), List.of()), r.created()));
        }
        return new CursorPage<>(out, more ? pageRows.get(pageRows.size() - 1).id() : null);
    }
}
