package com.project.quizmasterbackend.dto;

import java.math.BigDecimal;

/** A question in a quiz: its place, the marks that count in this quiz and the full question (staff view). */
public record QuizQuestionView(int position, Long questionId, BigDecimal marksOverride, BigDecimal effectiveMarks,
                               QuestionView question) {
}
