package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.support.QuestionRules;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * Create or replace a question. options go with SINGLE_CHOICE, MULTIPLE_CHOICE and TRUE_FALSE (in display order, one or
 * more marked correct); acceptedAnswers go with SHORT_ANSWER. marks default to 5, negativeMarks to 0. The per-type rules
 * are checked by QuestionRules and reported as 400 VALIDATION_FAILED with field paths like options[1].text.
 */
public record QuestionRequest(@NotNull QuestionType type,
                              @Size(max = 6000) String content,
                              BigDecimal marks,
                              BigDecimal negativeMarks,
                              @Size(max = 3000) String explanation,
                              @Size(max = 200) String imageKey,
                              Long categoryId,
                              @Valid @Size(max = 20) List<OptionInput> options,
                              @Valid @Size(max = 20) List<AcceptedAnswerInput> acceptedAnswers) {

    public record OptionInput(@Size(max = 1100) String text, boolean correct) {
    }

    public record AcceptedAnswerInput(@Size(max = 300) String answer, boolean caseSensitive) {
    }

    public QuestionRules.Draft toDraft() {
        return new QuestionRules.Draft(type, content, marks, negativeMarks, explanation, imageKey, categoryId,
                options == null ? List.of() : options.stream().map(o -> new QuestionRules.Option(o.text(), o.correct())).toList(),
                acceptedAnswers == null ? List.of() : acceptedAnswers.stream().map(a -> new QuestionRules.Answer(a.answer(), a.caseSensitive())).toList());
    }
}
