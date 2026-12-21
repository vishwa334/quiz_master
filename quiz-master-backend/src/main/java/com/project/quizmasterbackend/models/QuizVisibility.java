package com.project.quizmasterbackend.models;

/**
 * Who may see a published quiz. PUBLIC: anyone (public page comes in Phase 7). PLATFORM_MEMBERS: every logged-in user
 * (platform quizzes only, today's behaviour). ORGANISATION: members of the owning college it is assigned to, plus the
 * college's teachers and admins. PRIVATE: staff of the owning organisation only.
 */
public enum QuizVisibility {
    PUBLIC, PLATFORM_MEMBERS, ORGANISATION, PRIVATE
}
