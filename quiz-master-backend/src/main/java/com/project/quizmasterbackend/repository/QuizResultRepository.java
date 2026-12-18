package com.project.quizmasterbackend.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.project.quizmasterbackend.models.QuizResult;

import java.util.List;

public interface QuizResultRepository extends JpaRepository<QuizResult, Long> {
    List<QuizResult> findByUserId(Long userId);
    boolean existsByQuiz(com.project.quizmasterbackend.models.Quiz quiz);
    List<QuizResult> findByQuizResIdLessThanOrderByQuizResIdDesc(Long cursor, org.springframework.data.domain.Pageable page);
    List<QuizResult> findAllByOrderByQuizResIdDesc(org.springframework.data.domain.Pageable page);
}
