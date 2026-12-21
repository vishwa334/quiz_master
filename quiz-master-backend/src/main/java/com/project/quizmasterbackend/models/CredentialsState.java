package com.project.quizmasterbackend.models;

/** Life of the one-time credentials file of an import: AVAILABLE -> DOWNLOADED (once) or EXPIRED (after 24 h). */
public enum CredentialsState {
    NONE, AVAILABLE, DOWNLOADED, EXPIRED
}
