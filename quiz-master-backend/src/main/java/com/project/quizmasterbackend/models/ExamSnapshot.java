package com.project.quizmasterbackend.models;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.List;

/**
 * The questions of one attempt, frozen when it starts (stored as JSON on the attempt). Later edits of the question bank or of
 * the quiz never change a started attempt's marking. Holds the correct answers: it is only ever shown to staff.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ExamSnapshot(boolean negativeMarking, BigDecimal passMarks, List<Q> questions) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Q(long id, QuestionType type, String text, String imageKey, BigDecimal marks, BigDecimal negativeMarks,
                    String explanation, List<Opt> options, List<Accepted> acceptedAnswers) {
        public Q {
            options = options == null ? List.of() : options;
            acceptedAnswers = acceptedAnswers == null ? List.of() : acceptedAnswers;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Opt(long id, int position, String text, boolean correct) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Accepted(String answer, boolean caseSensitive) {
    }

    public ExamSnapshot {
        questions = questions == null ? List.of() : questions;
    }
}
