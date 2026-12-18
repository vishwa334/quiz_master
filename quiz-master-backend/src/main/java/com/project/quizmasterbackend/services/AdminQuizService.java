package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.QuizView;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** The platform admin's read-only view of every quiz of every organisation (the admin cannot change other organisations' quizzes). */
@Service
public class AdminQuizService {

    private final QuizRepository quizzes;
    private final CatalogViews views;

    public AdminQuizService(QuizRepository quizzes, CatalogViews views) {
        this.quizzes = quizzes;
        this.views = views;
    }

    @Transactional(readOnly = true)
    public CursorPage<QuizView> list(OrganisationType ownerType, Long ownerId, QuizStatus status, String q, Long cursor, int limit) {
        Specification<Quiz> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (ownerId != null) p.add(cb.equal(root.get("ownerOrganisationId"), ownerId));
            if (ownerType != null) {
                Subquery<Long> owners = query.subquery(Long.class);
                var o = owners.from(Organisation.class);
                owners.select(o.<Long>get("id")).where(cb.equal(o.get("type"), ownerType));
                p.add(root.get("ownerOrganisationId").in(owners));
            }
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (SpecSupport.hasText(q)) p.add(SpecSupport.containsIgnoreCase(cb, root.get("title"), SpecSupport.containsPattern(q)));
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<Quiz> rows = CursorPaging.fetch(quizzes, spec, "quizId", cursor, limit);
        return CursorPaging.page(rows, limit, Quiz::getQuizId, page -> views.quizzes(page, null));
    }

    @Transactional(readOnly = true)
    public QuizView get(long id) {
        return views.quiz(quizzes.findById(id).orElseThrow(() -> new NotFoundException("Quiz", id)), null);
    }
}
