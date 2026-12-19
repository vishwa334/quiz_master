package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.QuizAttempt;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Result reports read attempts as light rows (the marks and a few columns), never as entities: an entity carries the whole
 * question snapshot, which a report of thousands of attempts must not load. Paged by id (cursor), so memory stays constant.
 */
@Component
public class AttemptRows {

    /** One attempt's result columns. percentage and grade are frozen at publish (null before). */
    public record Row(Long id, Long quizId, Long userId, int attemptNo, AttemptStatus status, Instant submittedAt, Instant publishedAt,
                      BigDecimal score, BigDecimal maxScore, BigDecimal percentage, String grade, Boolean passed, Integer timeTakenSeconds,
                      String verificationCode) {
    }

    @PersistenceContext
    private EntityManager em;

    /** Rows matching the specification with id above (ascending) or below (descending) the cursor, at most limit of them. */
    public List<Row> fetch(Specification<QuizAttempt> spec, Long cursor, boolean ascending, int limit) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> q = cb.createTupleQuery();
        Root<QuizAttempt> r = q.from(QuizAttempt.class);
        q.multiselect(r.get("id"), r.get("quizId"), r.get("userId"), r.get("attemptNo"), r.get("status"), r.get("submittedAt"),
                r.get("publishedAt"), r.get("score"), r.get("maxScore"), r.get("percentage"), r.get("grade"), r.get("passed"),
                r.get("timeTakenSeconds"), r.get("verificationCode"));
        List<Predicate> where = new ArrayList<>();
        Predicate base = spec.toPredicate(r, q, cb);
        if (base != null) where.add(base);
        if (cursor != null) where.add(ascending ? cb.greaterThan(r.<Long>get("id"), cursor) : cb.lessThan(r.<Long>get("id"), cursor));
        q.where(where.toArray(new Predicate[0]));
        q.orderBy(ascending ? cb.asc(r.get("id")) : cb.desc(r.get("id")));
        List<Row> out = new ArrayList<>();
        for (Tuple t : em.createQuery(q).setMaxResults(limit).getResultList()) {
            out.add(new Row(t.get(0, Long.class), t.get(1, Long.class), t.get(2, Long.class), t.get(3, Integer.class), t.get(4, AttemptStatus.class),
                    t.get(5, Instant.class), t.get(6, Instant.class), t.get(7, BigDecimal.class), t.get(8, BigDecimal.class), t.get(9, BigDecimal.class),
                    t.get(10, String.class), t.get(11, Boolean.class), t.get(12, Integer.class), t.get(13, String.class)));
        }
        return out;
    }

    /** Only evaluated and published attempts have a final result worth reporting. */
    public static Specification<QuizAttempt> reportable() {
        return (root, query, cb) -> root.get("status").in(AttemptStatus.EVALUATED, AttemptStatus.PUBLISHED);
    }
}
