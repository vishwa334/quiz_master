package com.project.quizmasterbackend.learning;

/**
 * Who may read published content. PUBLIC: anyone, logged out included. COLLEGE: members of the owning college.
 * DEPARTMENT: members of the selected departments of the owning college (and its college admins).
 */
public enum LearningVisibility {
    PUBLIC, COLLEGE, DEPARTMENT
}
