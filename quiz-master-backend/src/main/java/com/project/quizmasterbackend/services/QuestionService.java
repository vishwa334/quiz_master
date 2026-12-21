package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.LegacyQuestionRequest;
import com.project.quizmasterbackend.dto.QuestionResponse;

import java.util.List;

/** The old question endpoints (one quiz per question, four options, answer "optionN"), built on the question bank tables. */
public interface QuestionService {
    QuestionResponse addQuestion(LegacyQuestionRequest request);
    /** What the caller may see: admin all platform questions that fit the old shape, others those of published platform quizzes. */
    List<QuestionResponse> getQuestions();
    /** @throws com.project.quizmasterbackend.exceptions.NotFoundException if missing or not visible */
    QuestionResponse getQuestion(Long quesId);
    QuestionResponse updateQuestion(Long quesId, LegacyQuestionRequest changes);
    void deleteQuestion(Long questionId);
    /** The questions of one quiz in quiz order (404 when the quiz is not visible to the caller). */
    List<QuestionResponse> getQuestionsByQuiz(Long quizId);
}
