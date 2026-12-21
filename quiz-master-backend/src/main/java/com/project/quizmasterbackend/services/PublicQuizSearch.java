package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.models.Difficulty;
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
 * The public quiz list as one SQL statement (keyset paging, no offsets, no count query): PUBLISHED + PUBLIC quizzes of ACTIVE
 * owners, newest published first, or most attempted in the last 30 days first (ties: newest). The cursor is opaque
 * ("L.{micros}.{id}" or "P.{attempts}.{id}") and only valid for the sort that produced it. It returns ids only; the caller
 * loads the quizzes and everything shown with them in batches.
 */
@Component
public class PublicQuizSearch {

    public static final int POPULAR_DAYS = 30;

    public enum Sort {
        LATEST, POPULAR
    }

    /** Every filter is optional (null = no filter). free: true = price 0, false = paid. */
    public record Filters(String text, Collection<Long> categoryIds, Difficulty difficulty, Boolean free, String ownerSlug) {
        public static final Filters NONE = new Filters(null, null, null, null, null);
    }

    public record Result(List<Long> ids, String nextCursor) {
    }

    private record Row(long id, Instant publishedAt, long attempts) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public PublicQuizSearch(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String RECENT_ATTEMPTS = "(SELECT quiz_quiz_id AS qid, count(*) AS cnt FROM quiz_results "
            + "WHERE attempted_at >= :since GROUP BY quiz_quiz_id) p ON p.qid = q.quiz_id";

    public Result search(Filters f, Sort sort, String cursor, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource("limit", limit + 1);
        StringBuilder sql = new StringBuilder("SELECT q.quiz_id, q.published_at, COALESCE(p.cnt, 0) AS attempts FROM quizzes q "
                + "JOIN organisation o ON o.id = q.owner_organisation_id LEFT JOIN ").append(RECENT_ATTEMPTS)
                .append(" WHERE q.status = 'PUBLISHED' AND q.visibility = 'PUBLIC' AND q.public_slug IS NOT NULL AND o.status = 'ACTIVE'");
        params.addValue("since", since());
        if (f != null) {
            if (SpecSupport.hasText(f.text())) {
                sql.append(" AND (lower(q.title) LIKE :text ESCAPE '\\' OR lower(q.description) LIKE :text ESCAPE '\\')");
                params.addValue("text", SpecSupport.containsPattern(f.text()));
            }
            if (f.categoryIds() != null) {
                if (f.categoryIds().isEmpty()) sql.append(" AND false");
                else {
                    sql.append(" AND q.category_cat_id IN (:categoryIds)");
                    params.addValue("categoryIds", f.categoryIds());
                }
            }
            if (f.difficulty() != null) {
                sql.append(" AND q.difficulty = :difficulty");
                params.addValue("difficulty", f.difficulty().name());
            }
            if (f.free() != null) sql.append(f.free() ? " AND q.price_paise = 0" : " AND q.price_paise > 0");
            if (SpecSupport.hasText(f.ownerSlug())) {
                sql.append(" AND o.type = 'INDIVIDUAL' AND o.slug = :ownerSlug");
                params.addValue("ownerSlug", f.ownerSlug().trim().toLowerCase(java.util.Locale.ROOT));
            }
        }
        if (sort == Sort.POPULAR) {
            if (cursor != null) {
                String[] c = parse(cursor, 'P');
                sql.append(" AND (COALESCE(p.cnt, 0), q.quiz_id) < (:cursorAttempts, :cursorId)");
                params.addValue("cursorAttempts", Long.parseLong(c[0]));
                params.addValue("cursorId", Long.parseLong(c[1]));
            }
            sql.append(" ORDER BY COALESCE(p.cnt, 0) DESC, q.quiz_id DESC");
        } else {
            if (cursor != null) {
                String[] c = parse(cursor, 'L');
                long micros = Long.parseLong(c[0]);
                sql.append(" AND (q.published_at, q.quiz_id) < (:cursorAt, :cursorId)");
                params.addValue("cursorAt", OffsetDateTime.ofInstant(Instant.EPOCH.plus(Duration.ofNanos(micros * 1000)), ZoneOffset.UTC));
                params.addValue("cursorId", Long.parseLong(c[1]));
            }
            sql.append(" ORDER BY q.published_at DESC, q.quiz_id DESC");
        }
        sql.append(" LIMIT :limit");
        List<Row> rows = new ArrayList<>(jdbc.query(sql.toString(), params, (rs, i) -> {
            java.sql.Timestamp at = rs.getTimestamp(2);
            return new Row(rs.getLong(1), at == null ? Instant.EPOCH : at.toInstant(), rs.getLong(3));
        }));
        boolean more = rows.size() > limit;
        if (more) rows = rows.subList(0, limit);
        String next = null;
        if (more) {
            Row last = rows.get(rows.size() - 1);
            next = sort == Sort.POPULAR ? "P." + last.attempts() + "." + last.id() : "L." + micros(last.publishedAt()) + "." + last.id();
        }
        return new Result(rows.stream().map(Row::id).toList(), next);
    }

    /** The public quizzes with at least one attempt in the last 30 days, most attempted first (home page "Popular"). */
    public List<Long> popularNow(int limit) {
        String sql = "SELECT q.quiz_id FROM quizzes q JOIN organisation o ON o.id = q.owner_organisation_id JOIN " + RECENT_ATTEMPTS
                + " WHERE q.status = 'PUBLISHED' AND q.visibility = 'PUBLIC' AND q.public_slug IS NOT NULL AND o.status = 'ACTIVE'"
                + " ORDER BY p.cnt DESC, q.quiz_id DESC LIMIT :limit";
        return jdbc.queryForList(sql, new MapSqlParameterSource("since", since()).addValue("limit", limit), Long.class);
    }

    private static OffsetDateTime since() {
        return OffsetDateTime.now(ZoneOffset.UTC).minusDays(POPULAR_DAYS);
    }

    private static long micros(Instant t) {
        return t.getEpochSecond() * 1_000_000L + t.getNano() / 1000;
    }

    /** "X.a.b" with the expected sort letter, else a 400 (IllegalArgumentException). */
    private static String[] parse(String cursor, char sort) {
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
