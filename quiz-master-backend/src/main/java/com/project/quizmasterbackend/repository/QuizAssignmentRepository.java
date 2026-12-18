package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.QuizAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuizAssignmentRepository extends JpaRepository<QuizAssignment, Long>, JpaSpecificationExecutor<QuizAssignment> {

    /** Every lookup that serves a request includes quiz and organisation: another college's assignment is a 404. */
    Optional<QuizAssignment> findByIdAndQuizIdAndOrganisationId(Long id, Long quizId, Long organisationId);

    /** Department ids of this quiz that are already assigned, among the candidates. */
    @Query("select a.departmentId from QuizAssignment a where a.quizId = :quizId and a.departmentId in :ids")
    List<Long> assignedDepartmentIds(@Param("quizId") long quizId, @Param("ids") Collection<Long> ids);

    /** Student user ids of this quiz that are already assigned directly, among the candidates. */
    @Query("select a.userId from QuizAssignment a where a.quizId = :quizId and a.userId in :ids")
    List<Long> assignedUserIds(@Param("quizId") long quizId, @Param("ids") Collection<Long> ids);

    List<QuizAssignment> findByQuizIdOrderByIdAsc(Long quizId);

    /** True when the quiz is assigned to the student directly or to one of the given departments. */
    @Query("select count(a) > 0 from QuizAssignment a where a.quizId = :quizId and (a.userId = :userId "
            + "or (a.departmentId is not null and a.departmentId in :departmentIds))")
    boolean isAssigned(@Param("quizId") long quizId, @Param("userId") long userId, @Param("departmentIds") Collection<Long> departmentIds);
}
