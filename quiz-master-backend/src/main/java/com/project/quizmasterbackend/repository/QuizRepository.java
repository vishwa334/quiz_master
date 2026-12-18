package com.project.quizmasterbackend.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.Quiz;

import java.util.List;

public interface QuizRepository extends JpaRepository<Quiz, Long> {
    List<Quiz> findByCategory(Category category);
    boolean existsByCategory(Category category);
}
