package com.project.quizmasterbackend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** The complete ordered list of a quiz's questions (replaces what is there). marksOverride (above 0) changes the marks for this quiz only. */
public record QuizQuestionsRequest(@NotNull @Size(max = 500) List<@Valid Item> questions) {

    public record Item(@NotNull Long questionId, BigDecimal marksOverride) {
    }
}
