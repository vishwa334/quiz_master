package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.support.SpecSupport;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The public list and the member feed as one SQL statement (keyset paging, no offsets, no count query): PUBLISHED items of ACTIVE owners
 * the viewer may read, newest published first or most read and downloaded first (ties: newest). Text search uses the generated
 * full-text column (GIN index). The cursor is opaque ("L.{micros}.{id}" or "P.{score}.{id}") and only valid for the sort that made it.
 * Returns ids only; the caller loads items and everything shown with them in batches.
 */
@Component
public class LearningSearch {

    public enum Sort {
        LATEST, POPULAR
    }

    /** Every filter is optional. {@code viewer} null = public content only; otherwise public plus the viewer's college and departments. */
    public record Filters(LearningKind kind, Collection<Long> categoryIds, String text, String tag, LearningViewer viewer) {
    }

    public record Result(List<Long> ids, String nextCursor) {
    }

    private record Row(long id, Instant publishedAt, long score) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public LearningSearch(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String SCORE = "(i.view_count + i.download_count)";

    public Result search(Filters f, Sort sort, String cursor, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource("limit", limit + 1);
        StringBuilder sql = new StringBuilder("SELECT i.id, i.published_at, " + SCORE + " AS score FROM learning_item i "
                + "JOIN organisation o ON o.id = i.organisation_id WHERE i.status = 'PUBLISHED' AND o.status = 'ACTIVE'");
        LearningViewer v = f.viewer();
        if (v == null || v.organisationId() == null) {
            sql.append(" AND i.visibility = 'PUBLIC'");
        } else {
            sql.append(" AND (i.visibility = 'PUBLIC' OR (i.organisation_id = :org AND (i.visibility = 'COLLEGE' OR (i.visibility = 'DEPARTMENT' AND (:admin OR EXISTS "
                    + "(SELECT 1 FROM learning_item_department d WHERE d.item_id = i.id AND d.department_id IN (:depts)))))))");
            params.addValue("org", v.organisationId());
            params.addValue("admin", v.collegeAdmin());
            params.addValue("depts", v.departmentIds().isEmpty() ? List.of(-1L) : v.departmentIds());
        }
        if (f.kind() != null) {
            sql.append(" AND i.kind = :kind");
            params.addValue("kind", f.kind().name());
        }
        if (f.categoryIds() != null) {
            if (f.categoryIds().isEmpty()) sql.append(" AND false");
            else {
                sql.append(" AND i.category_id IN (:categoryIds)");
                params.addValue("categoryIds", f.categoryIds());
            }
        }
        if (SpecSupport.hasText(f.text())) {
            sql.append(" AND i.search_vector @@ websearch_to_tsquery('english', :text)");
            params.addValue("text", f.text().trim());
        }
        if (SpecSupport.hasText(f.tag())) {
            sql.append(" AND i.tags @> ARRAY[CAST(:tag AS text)]");
            params.addValue("tag", f.tag().trim().toLowerCase(java.util.Locale.ROOT));
        }
        if (sort == Sort.POPULAR) {
            if (cursor != null) {
                String[] c = parse(cursor, 'P');
                sql.append(" AND (" + SCORE + ", i.id) < (:cursorScore, :cursorId)");
                params.addValue("cursorScore", Long.parseLong(c[0]));
                params.addValue("cursorId", Long.parseLong(c[1]));
            }
            sql.append(" ORDER BY " + SCORE + " DESC, i.id DESC");
        } else {
            if (cursor != null) {
                String[] c = parse(cursor, 'L');
                long micros = Long.parseLong(c[0]);
                sql.append(" AND (i.published_at, i.id) < (:cursorAt, :cursorId)");
                params.addValue("cursorAt", OffsetDateTime.ofInstant(Instant.EPOCH.plus(Duration.ofNanos(micros * 1000)), ZoneOffset.UTC));
                params.addValue("cursorId", Long.parseLong(c[1]));
            }
            sql.append(" ORDER BY i.published_at DESC, i.id DESC");
        }
        sql.append(" LIMIT :limit");
        List<Row> rows = new ArrayList<>(jdbc.query(sql.toString(), params, (rs, n) -> {
            java.sql.Timestamp at = rs.getTimestamp(2);
            return new Row(rs.getLong(1), at == null ? Instant.EPOCH : at.toInstant(), rs.getLong(3));
        }));
        boolean more = rows.size() > limit;
        if (more) rows = rows.subList(0, limit);
        String next = null;
        if (more) {
            Row last = rows.get(rows.size() - 1);
            next = sort == Sort.POPULAR ? "P." + last.score() + "." + last.id() : "L." + micros(last.publishedAt()) + "." + last.id();
        }
        return new Result(rows.stream().map(Row::id).toList(), next);
    }

    private static long micros(Instant t) {
        return t.getEpochSecond() * 1_000_000L + t.getNano() / 1000;
    }

    /** "X.a.b" with the expected sort letter, else a 400 (IllegalArgumentException). */
    static String[] parse(String cursor, char sort) {
        String[] parts = cursor.split("\\.");
        if (parts.length != 3 || parts[0].length() != 1 || parts[0].charAt(0) != sort) throw new IllegalArgumentException("bad cursor");
        try {
            Long.parseLong(parts[1]);
            Long.parseLong(parts[2]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad cursor");
        }
        return new String[]{parts[1], parts[2]};
    }
}
