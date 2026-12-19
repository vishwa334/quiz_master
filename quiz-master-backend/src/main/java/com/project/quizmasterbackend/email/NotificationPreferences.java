package com.project.quizmasterbackend.email;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Each person's switches for the non-critical notifications (table notification_preference; no row = on). */
@Component
public class NotificationPreferences {

    private final JdbcTemplate jdbc;

    public NotificationPreferences(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The editable categories of one user: category to on/off (every editable category is present). */
    @Transactional(readOnly = true)
    public Map<NotificationCategory, Boolean> of(long userId) {
        Map<NotificationCategory, Boolean> out = new EnumMap<>(NotificationCategory.class);
        for (NotificationCategory c : NotificationCategory.editable()) out.put(c, true);
        jdbc.query("select category, enabled from notification_preference where user_id = ?", rs -> {
            try {
                NotificationCategory c = NotificationCategory.valueOf(rs.getString(1));
                if (!c.critical()) out.put(c, rs.getBoolean(2));
            } catch (IllegalArgumentException ignored) {
                // a category that no longer exists
            }
        }, userId);
        return out;
    }

    /** True when the user has not switched the category off. Critical categories are always on. */
    @Transactional(readOnly = true)
    public boolean isEnabled(long userId, NotificationCategory category) {
        if (category.critical()) return true;
        List<Boolean> rows = jdbc.queryForList("select enabled from notification_preference where user_id = ? and category = ?", Boolean.class, userId, category.name());
        return rows.isEmpty() || rows.get(0);
    }

    /** Of the given users, those who switched the category off (one query for the whole page). */
    @Transactional(readOnly = true)
    public Set<Long> disabledAmong(NotificationCategory category, Collection<Long> userIds) {
        if (category.critical() || userIds.isEmpty()) return Set.of();
        String marks = String.join(",", java.util.Collections.nCopies(userIds.size(), "?"));
        Object[] args = new Object[userIds.size() + 1];
        args[0] = category.name();
        int i = 1;
        for (Long id : userIds) args[i++] = id;
        return new HashSet<>(jdbc.queryForList("select user_id from notification_preference where category = ? and enabled = false and user_id in (" + marks + ")", Long.class, args));
    }

    @Transactional
    public void set(long userId, NotificationCategory category, boolean enabled) {
        if (category.critical()) throw new IllegalArgumentException("Critical notifications cannot be switched off");
        jdbc.update("insert into notification_preference (user_id, category, enabled, updated_at) values (?, ?, ?, now()) "
                + "on conflict (user_id, category) do update set enabled = excluded.enabled, updated_at = now()", userId, category.name(), enabled);
    }
}
