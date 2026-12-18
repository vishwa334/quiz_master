package com.project.quizmasterbackend.models;

/** What commit did with a row: CREATED a new account, ADDED a membership to an existing user, or SKIPPED it. */
public enum ImportRowResult {
    CREATED, ADDED, SKIPPED
}
