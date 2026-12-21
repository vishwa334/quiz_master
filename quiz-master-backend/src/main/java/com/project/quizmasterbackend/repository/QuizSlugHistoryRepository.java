package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.QuizSlugHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuizSlugHistoryRepository extends JpaRepository<QuizSlugHistory, String> {
}
