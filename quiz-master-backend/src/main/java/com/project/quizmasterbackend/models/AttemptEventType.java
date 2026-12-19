package com.project.quizmasterbackend.models;

/** What the exam window reports about the student's behaviour. integrity() is true for the ones that count as a warning sign. */
public enum AttemptEventType {
    TAB_HIDDEN(true), TAB_VISIBLE(false), FULLSCREEN_EXIT(true), FULLSCREEN_ENTER(false), COPY_BLOCKED(true), PASTE_BLOCKED(true),
    CUT_BLOCKED(true), CONTEXT_MENU_BLOCKED(true), PRINT_SCREEN(true), PRINT_BLOCKED(true), LEAVE_PAGE(true), RESUMED(false), BLUR(true);

    private final boolean integrity;

    AttemptEventType(boolean integrity) {
        this.integrity = integrity;
    }

    public boolean integrity() {
        return integrity;
    }
}
