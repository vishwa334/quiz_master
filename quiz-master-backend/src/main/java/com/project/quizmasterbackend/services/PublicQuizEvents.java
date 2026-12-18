package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.repository.QuizRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Keeps the public side in step with every change to a quiz or to its owner, in the same transaction as the change:
 * a quiz that is PUBLIC and PUBLISHED gets its public link; a pinned quiz that is no longer eligible (unpublished, archived,
 * no longer public, owner suspended) is unpinned and audited; the home page cache is evicted once the change commits.
 */
@Service
public class PublicQuizEvents {

    private final PublicSlugService slugs;
    private final PublicHomeCache cache;
    private final QuizRepository quizzes;
    private final AuditService audit;

    public PublicQuizEvents(PublicSlugService slugs, PublicHomeCache cache, QuizRepository quizzes, AuditService audit) {
        this.slugs = slugs;
        this.cache = cache;
        this.quizzes = quizzes;
        this.audit = audit;
    }

    /** Call after any change to a persisted quiz's status, visibility, title or public link. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void quizChanged(Quiz quiz, Long actorUserId) {
        boolean live = quiz.getStatus() == QuizStatus.PUBLISHED && quiz.getVisibility() == QuizVisibility.PUBLIC;
        if (live) slugs.ensure(quiz);
        if (!live && quiz.getFeaturedRank() != null) {
            quiz.setFeaturedRank(null);
            audit.record(actorUserId, quiz.getOwnerOrganisationId(), AuditAction.QUIZ_FEATURED_CHANGED, "QUIZ", quiz.getQuizId(),
                    "unpinned automatically: " + quiz.getStatus() + "/" + quiz.getVisibility());
        }
        cache.evictAfterCommit();
    }

    /** Call when an organisation is suspended, reactivated or otherwise changes status: its pins go, the home rows refresh. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void ownerStatusChanged(long organisationId, boolean active, Long actorUserId) {
        if (!active) {
            List<Quiz> pinned = quizzes.findByOwnerOrganisationIdAndFeaturedRankIsNotNull(organisationId);
            for (Quiz q : pinned) {
                q.setFeaturedRank(null);
                audit.record(actorUserId, organisationId, AuditAction.QUIZ_FEATURED_CHANGED, "QUIZ", q.getQuizId(),
                        "unpinned automatically: owner suspended");
            }
        }
        cache.evictAfterCommit();
    }

    /** For changes that only affect what the rows show (a pin change, a deleted quiz). */
    public void homeChanged() {
        cache.evictAfterCommit();
    }
}
