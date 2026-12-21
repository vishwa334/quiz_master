package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of the old POST/PUT /api/question: content, up to four options, answer ("option1".."option4") and quiz.quizId. */
public record LegacyQuestionRequest(@NotBlank @Size(max = 5000) String content,
                                    String image,
                                    String option1, String option2, String option3, String option4,
                                    @NotBlank @Pattern(regexp = "option[1-4]", message = "answer must be option1, option2, option3 or option4") String answer,
                                    QuizRef quiz) {

    public record QuizRef(Long quizId) {
    }
}
