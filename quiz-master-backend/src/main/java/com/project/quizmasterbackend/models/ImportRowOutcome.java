package com.project.quizmasterbackend.models;

/** What a validated CSV row will do: create a new user (VALID), add a membership to an existing user, or nothing (ERROR). */
public enum ImportRowOutcome {
    VALID, EXISTING_USER, ERROR
}
