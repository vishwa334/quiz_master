package com.project.quizmasterbackend.models;

/** The five question types. Auto-marked types have a correct answer; DESCRIPTIVE is marked by hand in a later phase. */
public enum QuestionType {
    SINGLE_CHOICE, MULTIPLE_CHOICE, TRUE_FALSE, SHORT_ANSWER, DESCRIPTIVE;

    public boolean hasOptions() {
        return this == SINGLE_CHOICE || this == MULTIPLE_CHOICE || this == TRUE_FALSE;
    }

    /** True for the types the legacy exam page (four options, one answer) can show. */
    public boolean legacyCompatible() {
        return this == SINGLE_CHOICE || this == TRUE_FALSE;
    }
}
