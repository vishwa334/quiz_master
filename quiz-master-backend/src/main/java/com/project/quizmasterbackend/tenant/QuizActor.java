package com.project.quizmasterbackend.tenant;

import com.project.quizmasterbackend.models.QuizVisibility;

import java.util.EnumSet;
import java.util.Set;

/**
 * Who is working with quizzes and questions, and in which organisation: the platform admin (platform organisation),
 * a college admin or teacher (their college), or a creator (their own workspace). "Manager" means may change anything
 * the organisation owns; a teacher may only change what they created.
 */
public record QuizActor(long userId, long organisationId, Kind kind, boolean manager) {

    public enum Kind {
        PLATFORM, COLLEGE, CREATOR;

        /** Visibility values a quiz of this kind of owner may use. */
        public Set<QuizVisibility> allowedVisibility() {
            return switch (this) {
                case PLATFORM -> EnumSet.of(QuizVisibility.PUBLIC, QuizVisibility.PLATFORM_MEMBERS, QuizVisibility.PRIVATE);
                case COLLEGE -> EnumSet.of(QuizVisibility.PUBLIC, QuizVisibility.ORGANISATION, QuizVisibility.PRIVATE);
                case CREATOR -> EnumSet.of(QuizVisibility.PUBLIC, QuizVisibility.PRIVATE);
            };
        }

        public QuizVisibility defaultVisibility() {
            return switch (this) {
                case PLATFORM -> QuizVisibility.PLATFORM_MEMBERS;
                case COLLEGE -> QuizVisibility.ORGANISATION;
                case CREATOR -> QuizVisibility.PRIVATE;
            };
        }

        /** Only creators and the platform sell quizzes (the payment flow comes in Phase 11). */
        public boolean mayCharge() {
            return this != COLLEGE;
        }
    }

    /** The user id to store as author / audit actor (null when there is no real user, as in a mock-user test). */
    public Long author() {
        return userId > 0 ? userId : null;
    }

    /** True when this person may edit something created by createdBy (null = created by the system, platform only). */
    public boolean canEdit(Long createdBy) {
        return manager || (createdBy != null && createdBy == userId);
    }
}
