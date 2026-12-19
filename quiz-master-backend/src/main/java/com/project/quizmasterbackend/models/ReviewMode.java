package com.project.quizmasterbackend.models;

/**
 * What a student may review once a result is published (a setting of each quiz, default FULL).
 * SCORE_ONLY: only the score; MY_ANSWERS: own answers, marks and evaluator comments; FULL: also the correct answers and explanations.
 */
public enum ReviewMode {
    SCORE_ONLY, MY_ANSWERS, FULL;

    public boolean allowsReview() {
        return this != SCORE_ONLY;
    }

    public boolean showsCorrectAnswers() {
        return this == FULL;
    }
}
