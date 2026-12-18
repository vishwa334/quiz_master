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

    boolean existsByCategory(Category category);
}
