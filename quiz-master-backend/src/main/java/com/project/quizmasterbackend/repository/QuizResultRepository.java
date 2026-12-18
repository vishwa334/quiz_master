package com.project.quizmasterbackend.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.project.quizmasterbackend.models.QuizResult;

import java.util.List;

public interface QuizResultRepository extends JpaRepository<QuizResult, Long> {
    List<QuizResult> findByUserId(Long userId);
    /** Attempts one student has made on one quiz. */
    long countByQuiz_QuizIdAndUserId(Long quizId, Long userId);

    /** Per quiz: [quizId, attempts] of one student, among the given quizzes (one query for a whole page). */
    @org.springframework.data.jpa.repository.Query("select r.quiz.quizId, count(r) from QuizResult r where r.userId = :userId and r.quiz.quizId in :ids group by r.quiz.quizId")
    List<Object[]> attemptsOf(@org.springframework.data.repository.query.Param("userId") Long userId,
                              @org.springframework.data.repository.query.Param("ids") java.util.Collection<Long> ids);

    boolean existsByQuiz(com.project.quizmasterbackend.models.Quiz quiz);
    List<QuizResult> findByQuizResIdLessThanOrderByQuizResIdDesc(Long cursor, org.springframework.data.domain.Pageable page);
    List<QuizResult> findAllByOrderByQuizResIdDesc(org.springframework.data.domain.Pageable page);
}
