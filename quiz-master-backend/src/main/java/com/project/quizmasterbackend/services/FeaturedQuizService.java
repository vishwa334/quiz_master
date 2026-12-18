package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.FeaturedQuizView;
import com.project.quizmasterbackend.dto.FeaturedQuizzesView;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.PublicQuizRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.PlatformOrganisation;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Platform admin: the pinned ("featured") quizzes of the home page. Only a PUBLISHED, PUBLIC quiz of an ACTIVE owner can be
 * pinned (at most 12); one call replaces the whole ordered list, so a pin, an unpin and a reorder are the same step. Quizzes
 * that stop being eligible are unpinned automatically by {@link PublicQuizEvents}. Every change is audited.
 */
@Service
public class FeaturedQuizService {

    public static final int MAX = 12;

    private final QuizRepository quizzes;
    private final PublicQuizRepository publicQuizzes;
    private final OrganisationRepository organisations;
    private final PlatformOrganisation platform;
    private final AuditService audit;
    private final PublicQuizEvents events;
    private final TenantLookup lookup;

    public FeaturedQuizService(QuizRepository quizzes, PublicQuizRepository publicQuizzes, OrganisationRepository organisations,
                               PlatformOrganisation platform, AuditService audit, PublicQuizEvents events, TenantLookup lookup) {
        this.quizzes = quizzes;
        this.publicQuizzes = publicQuizzes;
        this.organisations = organisations;
        this.platform = platform;
        this.audit = audit;
        this.events = events;
        this.lookup = lookup;
    }

    /** The pinned quizzes in order. */
    @Transactional(readOnly = true)
    public FeaturedQuizzesView list() {
        return new FeaturedQuizzesView(views(quizzes.findByFeaturedRankIsNotNullOrderByFeaturedRankAscQuizIdAsc()), MAX);
    }

    /** Quizzes that could be pinned: public, published, owner active, not pinned yet; newest first; q matches the title. */
    @Transactional(readOnly = true)
    public CursorPage<FeaturedQuizView> candidates(String q, Long cursor, int limit) {
        Specification<Quiz> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("status"), QuizStatus.PUBLISHED));
            p.add(cb.equal(root.get("visibility"), QuizVisibility.PUBLIC));
            p.add(cb.isNotNull(root.get("publicSlug")));
            p.add(cb.isNull(root.get("featuredRank")));
            Subquery<Long> active = query.subquery(Long.class);
            var o = active.from(Organisation.class);
            active.select(o.get("id")).where(cb.equal(o.get("id"), root.get("ownerOrganisationId")),
                    cb.equal(o.get("status"), OrganisationStatus.ACTIVE));
            p.add(cb.exists(active));
            if (SpecSupport.hasText(q)) p.add(SpecSupport.containsIgnoreCase(cb, root.get("title"), SpecSupport.containsPattern(q)));
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<Quiz> rows = CursorPaging.fetch(quizzes, spec, "quizId", cursor, limit);
        return CursorPaging.page(rows, limit, Quiz::getQuizId, this::views);
    }

    /** Replaces the pinned list. Every problem is reported together (400 with "fields"). */
    @Transactional
    public FeaturedQuizzesView replace(List<Long> requested) {
        List<Long> ids = requested == null ? List.of() : requested;
        Map<String, String> errors = new LinkedHashMap<>();
        if (ids.size() > MAX) errors.put("quizIds", "At most " + MAX + " quizzes can be featured");
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < ids.size(); i++) {
            if (ids.get(i) == null || !seen.add(ids.get(i))) errors.put("quizIds[" + i + "]", "This quiz is listed twice");
        }
        Map<Long, Quiz> eligible = seen.isEmpty() ? Map.of()
                : publicQuizzes.publicByIds(seen).stream().collect(Collectors.toMap(Quiz::getQuizId, Function.identity()));
        for (int i = 0; i < ids.size(); i++) {
            Long id = ids.get(i);
            if (id != null && !eligible.containsKey(id)) errors.put("quizIds[" + i + "]", "Only published public quizzes of active owners can be featured");
        }
        if (!errors.isEmpty()) throw new FieldValidationException(errors);

        List<Quiz> pinned = quizzes.findByFeaturedRankIsNotNullOrderByFeaturedRankAscQuizIdAsc();
        List<Long> before = pinned.stream().map(Quiz::getQuizId).toList();
        for (Quiz q : pinned) {
            if (!eligible.containsKey(q.getQuizId())) q.setFeaturedRank(null);
        }
        for (int i = 0; i < ids.size(); i++) eligible.get(ids.get(i)).setFeaturedRank(i + 1);
        if (!before.equals(ids)) {
            audit.record(lookup.context().userId(), platform.id(), AuditAction.QUIZ_FEATURED_CHANGED, "QUIZ_FEATURED", null,
                    "from=" + before + " to=" + ids);
        }
        events.homeChanged();
        quizzes.flush();
        return list();
    }

    /** Owners and categories of a page in one query. */
    private List<FeaturedQuizView> views(List<Quiz> list) {
        if (list.isEmpty()) return List.of();
        Map<Long, Organisation> owners = organisations.findAllById(list.stream().map(Quiz::getOwnerOrganisationId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Organisation::getId, o -> o));
        return list.stream().map(q -> {
            Organisation o = owners.get(q.getOwnerOrganisationId());
            Category c = q.getCategory();
            return new FeaturedQuizView(q.getQuizId(), q.getTitle(), q.getPublicSlug(), c == null ? null : c.getCatId(),
                    c == null ? null : c.getTitle(), o == null ? null : o.getName(), o == null ? null : o.getType(),
                    q.getPublishedAt(), q.getFeaturedRank());
        }).toList();
    }
}
