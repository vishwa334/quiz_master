package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface QuestionRepository extends JpaRepository<Question, Long>, JpaSpecificationExecutor<Question> {

    /** Every request-serving lookup includes the owner: another organisation's question is a 404. */
    Optional<Question> findByQuesIdAndOwnerOrganisationId(Long quesId, Long ownerOrganisationId);

    boolean existsByCategoryId(Long categoryId);

    @Query("select count(q) from Question q where q.ownerOrganisationId = :orgId and q.createdBy = :userId")
    long countCreatedBy(@Param("orgId") long orgId, @Param("userId") long userId);
}
