package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.dto.CursorPage;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.function.Function;

/**
 * Shared cursor paging for lists ordered by id, highest first. No offsets and no count queries:
 * one extra row is fetched to know whether another page exists, and nextCursor is the last id returned.
 */
public final class CursorPaging {

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 100;

    private CursorPaging() {
    }

    /** Null gives the default (20); outside 1-100 is a 400 (same rule as /api/quizResult/all). */
    public static int limit(Integer requested) {
        if (requested == null) return DEFAULT_LIMIT;
        if (requested < 1 || requested > MAX_LIMIT) throw new IllegalArgumentException("limit must be 1-100");
        return requested;
    }

    /** "id &lt; cursor" (no condition when cursor is null). */
    public static <E> Specification<E> idBelow(String idProperty, Long cursor) {
        return (root, query, cb) -> cursor == null ? null : cb.lessThan(root.<Long>get(idProperty), cursor);
    }

    /** Fetches limit+1 rows, newest (highest id) first, matching the specification and the cursor. */
    public static <E> List<E> fetch(JpaSpecificationExecutor<E> repo, Specification<E> spec, Long cursor, int limit) {
        return fetch(repo, spec, "id", cursor, limit);
    }

    /** Same, for entities whose id property has another name (User.userId). */
    public static <E> List<E> fetch(JpaSpecificationExecutor<E> repo, Specification<E> spec, String idProperty, Long cursor, int limit) {
        Specification<E> all = Specification.<E>where(spec).and(idBelow(idProperty, cursor));
        return repo.findBy(all, q -> q.sortBy(Sort.by(Sort.Direction.DESC, idProperty)).limit(limit + 1).all());
    }

    /** Builds the page from the limit+1 fetched rows; the mapper may batch-load extra data for the whole page. */
    public static <E, T> CursorPage<T> page(List<E> fetched, int limit, Function<E, Long> idOf,
                                             Function<List<E>, List<T>> mapper) {
        boolean more = fetched.size() > limit;
        List<E> rows = more ? fetched.subList(0, limit) : fetched;
        Long next = more ? idOf.apply(rows.get(rows.size() - 1)) : null;
        return new CursorPage<>(mapper.apply(rows), next);
    }
}
