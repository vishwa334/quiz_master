package com.project.quizmasterbackend.models;

/** Why an attempt was submitted: the student pressed submit (MANUAL), their time ran out in the exam window (TIME_UP), or the server closed it after the deadline (AUTO_SERVER). */
public enum SubmitReason {
    MANUAL, TIME_UP, AUTO_SERVER
}
