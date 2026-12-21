package com.project.quizmasterbackend.services;

import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The statements of the exam engine that are better written in SQL: the per-student start lock, the idempotent answer upsert
 * (one statement per answer, batched), blank answer rows for the questions left alone, and the live monitor's per-attempt
 * numbers. They run in the caller's transaction.
 */
@Component
public class AttemptJdbc {

    /** One answer to save: the chosen option ids and/or the text, with the review and visited flags. */
    public record AnswerRow(long questionId, List<Long> selectedOptionIds, String text, boolean markedForReview, boolean visited) {
        boolean blank() {
            return selectedOptionIds.isEmpty() && (text == null || text.isBlank());
        }
    }

    /** Per attempt: how many questions have an answer and when the last answer was saved. */
    public record AnswerStats(long answered, Instant lastAnswerAt) {
    }

    private static final String UPSERT = "INSERT INTO attempt_answer (attempt_id, question_id, selected_option_ids, text_answer, marked_for_review, visited, answered_at) "
            + "VALUES (?, ?, ?::jsonb, ?, ?, ?, ?) ON CONFLICT (attempt_id, question_id) DO UPDATE SET "
            + "selected_option_ids = EXCLUDED.selected_option_ids, text_answer = EXCLUDED.text_answer, "
            + "marked_for_review = EXCLUDED.marked_for_review, visited = EXCLUDED.visited, answered_at = EXCLUDED.answered_at";

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final boolean autosaveAsyncCommit;

    public AttemptJdbc(JdbcTemplate jdbc, NamedParameterJdbcTemplate named,
                       @org.springframework.beans.factory.annotation.Value("${app.exam.autosave-async-commit:false}") boolean autosaveAsyncCommit) {
        this.jdbc = jdbc;
        this.named = named;
        this.autosaveAsyncCommit = autosaveAsyncCommit;
    }

    /**
     * Optional (setting app.exam.autosave-async-commit, off by default): lets the transaction of an answer save return before the
     * database has flushed its log to disk (the database still commits it in order; after a crash of the database server itself the
     * last fraction of a second of saves could be missing, never a half-written one). A save is repeated by the browser on every
     * change and everything is re-sent after a gap, and submitting and every other write stay fully durable. It takes the log flush
     * (the slowest step on a busy or slow disk) out of the answer the student is waiting for. Call it first thing in the transaction.
     */
    public void relaxDurabilityForAutosave() {
        if (autosaveAsyncCommit) jdbc.execute("set local synchronous_commit = off");
    }

    /**
     * Takes a transaction-scoped lock for one student and quiz: two quick "start" calls of the same student wait for each other,
     * so exactly one attempt is created (the second one resumes it). Released at commit or rollback.
     */
    public void lockStart(long quizId, long userId) {
        final long key = 0x4558414D00000000L ^ (quizId * 1_000_003L + userId);
        jdbc.execute((java.sql.Connection con) -> {
            try (PreparedStatement ps = con.prepareStatement("select pg_advisory_xact_lock(?)")) {
                ps.setLong(1, key);
                ps.execute();
            }
            return null;
        });
    }

    /** Saves the answers (insert or replace), one row per question; answered_at is the server time when there is an answer. */
    public void upsert(long attemptId, List<AnswerRow> rows, Instant now) {
        if (rows.isEmpty()) return;
        OffsetDateTime at = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        jdbc.batchUpdate(UPSERT, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                AnswerRow r = rows.get(i);
                ps.setLong(1, attemptId);
                ps.setLong(2, r.questionId());
                ps.setString(3, r.selectedOptionIds().stream().map(String::valueOf).collect(Collectors.joining(",", "[", "]")));
                if (r.text() == null) ps.setNull(4, Types.VARCHAR);
                else ps.setString(4, r.text());
                ps.setBoolean(5, r.markedForReview());
                ps.setBoolean(6, r.visited());
                if (r.blank()) ps.setNull(7, Types.TIMESTAMP_WITH_TIMEZONE);
                else ps.setObject(7, at);
            }

            @Override
            public int getBatchSize() {
                return rows.size();
            }
        });
    }

    /** Makes sure every question has an answer row (blank ones are added), so marking and review read one row per question. */
    public void ensureRows(long attemptId, Collection<Long> questionIds) {
        if (questionIds.isEmpty()) return;
        List<Long> ids = List.copyOf(questionIds);
        jdbc.batchUpdate("INSERT INTO attempt_answer (attempt_id, question_id) VALUES (?, ?) ON CONFLICT (attempt_id, question_id) DO NOTHING",
                new BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(PreparedStatement ps, int i) throws SQLException {
                        ps.setLong(1, attemptId);
                        ps.setLong(2, ids.get(i));
                    }

                    @Override
                    public int getBatchSize() {
                        return ids.size();
                    }
                });
    }

    /** Answered question counts and last save time for a page of attempts, in one query. */
    public Map<Long, AnswerStats> answerStats(Collection<Long> attemptIds) {
        Map<Long, AnswerStats> out = new HashMap<>();
        if (attemptIds.isEmpty()) return out;
        named.query("SELECT attempt_id, count(*) FILTER (WHERE jsonb_array_length(selected_option_ids) > 0 OR btrim(COALESCE(text_answer, '')) <> '') AS answered, "
                        + "max(answered_at) AS last_at FROM attempt_answer WHERE attempt_id IN (:ids) GROUP BY attempt_id",
                new MapSqlParameterSource("ids", attemptIds), rs -> {
                    java.sql.Timestamp t = rs.getTimestamp("last_at");
                    out.put(rs.getLong("attempt_id"), new AnswerStats(rs.getLong("answered"), t == null ? null : t.toInstant()));
                });
        return out;
    }
}
