package com.project.quizmasterbackend.learning;

import java.util.ArrayList;
import java.util.List;

/**
 * Which buttons the screen should offer for an item, decided on the server so the screens hold no workflow rules. Pure function of the
 * item's state: the author side (edit, submit, publish, unpublish, archive...) or the admin side (approve, reject, take down, restore).
 */
public final class LearningActions {

    private LearningActions() {
    }

    public static List<String> of(LearningItem item, LearningViews.Perspective perspective, boolean needsReview, boolean hasPendingRevision, boolean hasFile) {
        List<String> a = new ArrayList<>();
        LearningStatus s = item.getStatus();
        if (perspective == LearningViews.Perspective.ADMIN) {
            if (s == LearningStatus.IN_REVIEW || (s == LearningStatus.PUBLISHED && hasPendingRevision)) {
                a.add("APPROVE");
                a.add("REJECT");
            }
            if (s.canBeTakenDown()) a.add("TAKE_DOWN");
            if (s == LearningStatus.TAKEN_DOWN) a.add("RESTORE");
            return a;
        }
        if (s.editable()) a.add("EDIT");
        // the file of a note can be uploaded or replaced while the note can be edited
        if (item.getKind() == LearningKind.NOTE && s.editable()) a.add("UPLOAD_FILE");
        switch (s) {
            case DRAFT, UNPUBLISHED -> {
                a.add(needsReview ? "SUBMIT" : "PUBLISH");
                if (s == LearningStatus.UNPUBLISHED) a.add("MOVE_TO_DRAFT");
            }
            case REJECTED -> a.add("MOVE_TO_DRAFT");
            case IN_REVIEW -> a.add("WITHDRAW");
            case PUBLISHED -> {
                a.add("UNPUBLISH");
                if (hasPendingRevision) a.add("DISCARD_REVISION");
            }
            case ARCHIVED -> a.add("UNARCHIVE");
            default -> {
            }
        }
        if (s != LearningStatus.ARCHIVED && s != LearningStatus.TAKEN_DOWN) a.add("ARCHIVE");
        if (s == LearningStatus.DRAFT && item.getPublishedAt() == null) a.add("DELETE");
        return a;
    }
}
