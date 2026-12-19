package com.project.quizmasterbackend.learning;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * View and download counters. A view counts once per person (user id, or address when not signed in) and item in each window
 * (30 minutes by default), kept in memory with finished windows dropped as the table grows; the counter is one atomic SQL update, so
 * counting never locks or re-saves the item. A counted download adds a row to learning_download and bumps the item's total in the same
 * transaction. Both run in their own transaction, so a read-only page request can still count.
 */
@Component
public class LearningStats {

    static final int CLEAN_ABOVE = 20_000;

    private final JdbcTemplate jdbc;
    private final long windowMillis;
    private final LongSupplier clock;
    private final ConcurrentHashMap<String, Long> seen = new ConcurrentHashMap<>();

    @Autowired
    public LearningStats(JdbcTemplate jdbc, @Value("${app.learning.view-window-minutes:30}") long windowMinutes) {
        this(jdbc, windowMinutes * 60_000L, System::currentTimeMillis);
    }

    LearningStats(JdbcTemplate jdbc, long windowMillis, LongSupplier clock) {
        this.jdbc = jdbc;
        this.windowMillis = windowMillis;
        this.clock = clock;
    }

    /** Counts a view unless this person already viewed the item inside the window. Returns whether it was counted. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordView(long itemId, String viewerKey) {
        if (!firstInWindow(itemId + "|" + viewerKey)) return false;
        jdbc.update("UPDATE learning_item SET view_count = view_count + 1 WHERE id = ?", itemId);
        return true;
    }

    boolean firstInWindow(String key) {
        long now = clock.getAsLong();
        if (seen.size() > CLEAN_ABOVE) seen.entrySet().removeIf(e -> now - e.getValue() >= windowMillis);
        boolean[] counted = {false};
        seen.compute(key, (k, at) -> {
            if (at == null || now - at >= windowMillis) {
                counted[0] = true;
                return now;
            }
            return at;
        });
        return counted[0];
    }

    /** One counted download (userId null when the person is not signed in). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDownload(long itemId, Long userId) {
        jdbc.update("INSERT INTO learning_download (item_id, user_id) VALUES (?, ?)", itemId, userId);
        jdbc.update("UPDATE learning_item SET download_count = download_count + 1 WHERE id = ?", itemId);
    }

    /** Slug history. The old link of an item stays reserved and redirects. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void rememberSlug(LearningKind kind, String oldSlug, long itemId) {
        jdbc.update("INSERT INTO learning_slug_history (kind, old_slug, item_id) VALUES (?, ?, ?) ON CONFLICT (kind, old_slug) DO UPDATE SET item_id = EXCLUDED.item_id",
                kind.name(), oldSlug, itemId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void forgetSlug(LearningKind kind, String slug) {
        jdbc.update("DELETE FROM learning_slug_history WHERE kind = ? AND old_slug = ?", kind.name(), slug);
    }

    @Transactional(readOnly = true)
    public Long itemOfOldSlug(LearningKind kind, String slug) {
        var ids = jdbc.queryForList("SELECT item_id FROM learning_slug_history WHERE kind = ? AND old_slug = ?", Long.class, kind.name(), slug);
        return ids.isEmpty() ? null : ids.get(0);
    }

    /** True when the slug is an old link of another item (so it cannot be given to this one). */
    @Transactional(readOnly = true)
    public boolean oldSlugOfAnother(LearningKind kind, String slug, Long ownItemId) {
        Long owner = itemOfOldSlug(kind, slug);
        return owner != null && !owner.equals(ownItemId);
    }
}
