package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.QuizAttempt;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuizAttemptRepository extends JpaRepository<QuizAttempt, Long>, JpaSpecificationExecutor<QuizAttempt> {

    /** The attempt row locked for the rest of the transaction: saves, events, submit and marking of one attempt never race. */
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from QuizAttempt a where a.id = :id")
    Optional<QuizAttempt> lockById(@Param("id") Long id);

    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from QuizAttempt a where a.quizId = :quizId and a.userId = :userId and a.status = com.project.quizmasterbackend.models.AttemptStatus.IN_PROGRESS")
    Optional<QuizAttempt> lockRunning(@Param("quizId") Long quizId, @Param("userId") Long userId);

    /** Attempts of one student at one quiz (every status, a running one included): the number used against max_attempts. */
    long countByQuizIdAndUserId(Long quizId, Long userId);

    @Query("select coalesce(max(a.attemptNo), 0) from QuizAttempt a where a.quizId = :quizId and a.userId = :userId")
    int maxAttemptNo(@Param("quizId") Long quizId, @Param("userId") Long userId);

    boolean existsByQuizId(Long quizId);

    /** The given verification codes that are already used (so a batch of new codes can be checked in one query). */
    @Query("select a.verificationCode from QuizAttempt a where a.verificationCode in :codes")
    List<String> existingCodes(@Param("codes") Collection<String> codes);

    Optional<QuizAttempt> findByVerificationCode(String verificationCode);

    /** [id, percentage, grade, quizId] of the given attempts without loading their question snapshots. */
    @Query("select a.id, a.percentage, a.grade, a.quizId from QuizAttempt a where a.id in :ids")
    List<Object[]> resultFieldsOf(@Param("ids") Collection<Long> ids);

    /** Per quiz: [quizId, attempts] of one student, among the given quizzes (one query for a whole page). */
    @Query("select a.quizId, count(a) from QuizAttempt a where a.userId = :userId and a.quizId in :ids group by a.quizId")
    List<Object[]> attemptsOf(@Param("userId") Long userId, @Param("ids") Collection<Long> ids);

    /** [quizId, attemptId] of the student's running attempts whose time has not run out, among the given quizzes. */
    @Query("select a.quizId, a.id from QuizAttempt a where a.userId = :userId and a.quizId in :ids "
            + "and a.status = com.project.quizmasterbackend.models.AttemptStatus.IN_PROGRESS and a.deadlineAt >= :now")
    List<Object[]> runningOf(@Param("userId") Long userId, @Param("ids") Collection<Long> ids, @Param("now") Instant now);

    /** Running attempts whose deadline is before the cutoff, oldest first (the auto-submit job). */
    @Query("select a.id from QuizAttempt a where a.status = com.project.quizmasterbackend.models.AttemptStatus.IN_PROGRESS "
            + "and a.deadlineAt < :cutoff order by a.deadlineAt")
    List<Long> expiredRunningIds(@Param("cutoff") Instant cutoff, Pageable page);

    /** Of the given students, those who have any attempt (started, running or finished) of the quiz: reminders and cancellations skip them. */
    @Query("select distinct a.userId from QuizAttempt a where a.quizId = :quizId and a.userId in :userIds")
    List<Long> userIdsWithAttempt(@Param("quizId") Long quizId, @Param("userIds") Collection<Long> userIds);
}
