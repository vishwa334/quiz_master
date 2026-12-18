package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface QuizRepository extends JpaRepository<Quiz, Long>, JpaSpecificationExecutor<Quiz> {

    /** Every request-serving lookup includes the owner: another organisation's quiz is a 404. */
    Optional<Quiz> findByQuizIdAndOwnerOrganisationId(Long quizId, Long ownerOrganisationId);

    boolean existsByOwnerOrganisationIdAndSlug(Long ownerOrganisationId, String slug);

    boolean existsByOwnerOrganisationIdAndSlugAndQuizIdNot(Long ownerOrganisationId, String slug, Long quizId);

    // Legacy catalogue (platform quizzes only).
    List<Quiz> findByOwnerOrganisationIdOrderByQuizId(Long ownerOrganisationId);

    List<Quiz> findByOwnerOrganisationIdAndStatusOrderByQuizId(Long ownerOrganisationId, QuizStatus status);

    List<Quiz> findByOwnerOrganisationIdAndCategoryInOrderByQuizId(Long ownerOrganisationId, List<Category> categories);

    List<Quiz> findByOwnerOrganisationIdAndStatusAndCategoryInOrderByQuizId(Long ownerOrganisationId, QuizStatus status, List<Category> categories);

    /** The quiz row locked for the rest of the transaction (attempt limit checks must not race). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select q from Quiz q where q.quizId = :id")
    Optional<Quiz> lockById(@org.springframework.data.repository.query.Param("id") Long id);

    boolean existsByCategory(Category category);

    // Public links (Phase 7): unique across the platform.
    Optional<Quiz> findByPublicSlug(String publicSlug);

    boolean existsByPublicSlug(String publicSlug);

    boolean existsByPublicSlugAndQuizIdNot(String publicSlug, Long quizId);

    /** Quizzes of one organisation that are pinned (to unpin them when the owner is suspended). */
    List<Quiz> findByOwnerOrganisationIdAndFeaturedRankIsNotNull(Long ownerOrganisationId);

    /** Every pinned quiz, in pin order (the admin screen; may include ones that stopped being eligible). */
    List<Quiz> findByFeaturedRankIsNotNullOrderByFeaturedRankAscQuizIdAsc();
}
