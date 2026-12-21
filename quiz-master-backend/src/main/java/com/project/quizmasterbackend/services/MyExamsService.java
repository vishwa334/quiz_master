package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ExamCardView;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAssignment;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.QuizAccessPolicy.WindowState;
import com.project.quizmasterbackend.tenant.PlatformOrganisation;
import com.project.quizmasterbackend.tenant.QuizViewer;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The student's exam list: PUBLISHED quizzes shared with all members of the platform, plus the PUBLISHED college quizzes
 * assigned to the caller (directly or through their department) in the college of their token. Free PUBLIC quizzes
 * appear in the explore pages of a later phase. Filtered by exam window in the database, cursor-paged, and every extra
 * (question counts, attempts, running attempt, owners, engine flag) is loaded for the whole page in one query each.
 */
@Service
public class MyExamsService {

    private final QuizRepository quizzes;
    private final QuizQuestionRepository links;
    private final QuizAttemptRepository attemptRepository;
    private final OrganisationRepository organisations;
    private final QuizAccessService access;
    private final PlatformOrganisation platform;

    public MyExamsService(QuizRepository quizzes, QuizQuestionRepository links, QuizAttemptRepository attemptRepository,
                          OrganisationRepository organisations, QuizAccessService access, PlatformOrganisation platform) {
        this.quizzes = quizzes;
        this.links = links;
        this.attemptRepository = attemptRepository;
        this.organisations = organisations;
        this.access = access;
        this.platform = platform;
    }

    /** @param state only exams in this window state; null = all three */
    @Transactional(readOnly = true)
    public CursorPage<ExamCardView> list(WindowState state, Long cursor, int limit) {
        QuizViewer viewer = access.viewer();
        if (viewer == null) throw new AccessDeniedException("Not authenticated");
        Instant now = Instant.now();
        long platformId = platform.id();
        boolean student = viewer.organisationId() != null && viewer.has(com.project.quizmasterbackend.models.MembershipRole.STUDENT);
        Set<Long> depts = viewer.studentDepartmentIds();

        Specification<Quiz> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("status"), QuizStatus.PUBLISHED));
            Predicate members = cb.and(cb.equal(root.get("visibility"), QuizVisibility.PLATFORM_MEMBERS), cb.equal(root.get("ownerOrganisationId"), platformId));
            Predicate shared = members;
            if (student) {
                Subquery<Long> sub = query.subquery(Long.class);
                var a = sub.from(QuizAssignment.class);
                Predicate target = cb.equal(a.get("userId"), viewer.userId());
                if (!depts.isEmpty()) target = cb.or(target, a.get("departmentId").in(depts));
                sub.select(a.get("id")).where(cb.equal(a.get("quizId"), root.get("quizId")), target);
                shared = cb.or(members, cb.and(cb.equal(root.get("visibility"), QuizVisibility.ORGANISATION),
                        cb.equal(root.get("ownerOrganisationId"), viewer.organisationId()), cb.exists(sub)));
            }
            p.add(shared);
            if (state == WindowState.UPCOMING) p.add(cb.greaterThan(root.<Instant>get("startsAt"), now));
            if (state == WindowState.CLOSED) p.add(cb.lessThan(root.<Instant>get("endsAt"), now));
            if (state == WindowState.AVAILABLE) {
                p.add(cb.or(cb.isNull(root.get("startsAt")), cb.lessThanOrEqualTo(root.<Instant>get("startsAt"), now)));
                p.add(cb.or(cb.isNull(root.get("endsAt")), cb.greaterThanOrEqualTo(root.<Instant>get("endsAt"), now)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<Quiz> rows = CursorPaging.fetch(quizzes, spec, "quizId", cursor, limit);
        return CursorPaging.page(rows, limit, Quiz::getQuizId, page -> cards(page, viewer, now));
    }

    private List<ExamCardView> cards(List<Quiz> page, QuizViewer viewer, Instant now) {
        if (page.isEmpty()) return List.of();
        List<Long> ids = page.stream().map(Quiz::getQuizId).toList();
        Map<Long, Object[]> stats = new HashMap<>();
        for (Object[] r : links.activeStatsOf(ids)) stats.put((Long) r[0], r);
        Map<Long, Long> attempts = new HashMap<>();
        for (Object[] r : attemptRepository.attemptsOf(viewer.userId(), ids)) attempts.put((Long) r[0], (Long) r[1]);
        Map<Long, Long> running = new HashMap<>();
        for (Object[] r : attemptRepository.runningOf(viewer.userId(), ids, now)) running.put((Long) r[0], (Long) r[1]);
        Set<Long> engine = new HashSet<>(links.quizIdsNeedingEngine(ids));
        Map<Long, Organisation> owners = organisations.findAllById(page.stream().map(Quiz::getOwnerOrganisationId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Organisation::getId, o -> o));
        return page.stream().map(q -> {
            Object[] s = stats.get(q.getQuizId());
            Category c = q.getCategory();
            Organisation owner = owners.get(q.getOwnerOrganisationId());
            WindowState state = com.project.quizmasterbackend.support.QuizAccessPolicy.windowState(q, now);
            long used = attempts.getOrDefault(q.getQuizId(), 0L);
            boolean needsEngine = engine.contains(q.getQuizId());
            Long inProgress = running.get(q.getQuizId());
            // A student with a running attempt can always resume it (the window or the attempt limit do not apply to it).
            String blocked = inProgress != null ? null
                    : state == WindowState.UPCOMING ? "EXAM_NOT_OPEN"
                    : state == WindowState.CLOSED ? "EXAM_CLOSED"
                    : q.getMaxAttempts() != null && used >= q.getMaxAttempts() ? "ATTEMPTS_EXHAUSTED" : null;
            return new ExamCardView(q.getQuizId(), q.getTitle(), q.getSlug(), q.getDescription(), c == null ? null : c.getCatId(),
                    c == null ? null : c.getTitle(), q.getDifficulty(), q.getDurationMinutes(), s == null ? 0 : ((Long) s[1]).intValue(),
                    s == null ? BigDecimal.ZERO : (BigDecimal) s[2], q.getPassMarks(), q.isNegativeMarking(), q.getStartsAt(), q.getEndsAt(),
                    state, q.getMaxAttempts(), used, needsEngine, blocked == null, blocked, q.getOwnerOrganisationId(),
                    owner == null ? null : owner.getName(), owner == null ? null : owner.getType(),
                    q.getVisibility() == QuizVisibility.ORGANISATION ? "ASSIGNED" : "PLATFORM", inProgress);
        }).toList();
    }
}
