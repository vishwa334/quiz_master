package com.project.quizmasterbackend.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;

import java.util.List;


public interface QuestionRepository extends JpaRepository<Question, Long> {
    List<Question> findByQuiz(Quiz quiz);
}
