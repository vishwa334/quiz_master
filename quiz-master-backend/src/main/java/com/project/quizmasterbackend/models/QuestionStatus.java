package com.project.quizmasterbackend.models;

/** ACTIVE questions can be picked into quizzes; ARCHIVED ones are kept (history) but hidden from the bank by default. */
public enum QuestionStatus {
    ACTIVE, ARCHIVED
}
