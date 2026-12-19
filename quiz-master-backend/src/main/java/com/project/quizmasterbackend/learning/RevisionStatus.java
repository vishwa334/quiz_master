package com.project.quizmasterbackend.learning;

/** A pending edit of a published public item: PENDING -> APPROVED | REJECTED | DISCARDED (author) | MERGED (item left PUBLISHED). */
public enum RevisionStatus {
    PENDING, APPROVED, REJECTED, DISCARDED, MERGED
}
