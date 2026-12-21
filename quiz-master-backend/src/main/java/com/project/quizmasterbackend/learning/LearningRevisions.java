package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.models.MediaAsset;
import com.project.quizmasterbackend.repository.MediaAssetRepository;
import com.project.quizmasterbackend.services.MediaService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * The edit of a published public item that waits for review. The live item is never touched until the admin approves; then the pending
 * title, summary, body, video, replacement PDF and replacement cover replace the live ones in one step (the slug and the counters stay).
 * A rejected or withdrawn revision removes the files it brought. When the item stops being published (unpublish, archive) the edit is
 * moved into the item instead, so nothing the author wrote is lost. Runs inside the caller's transaction.
 */
@Component
public class LearningRevisions {

    private final LearningRevisionRepository revisions;
    private final LearningNoteFileRepository noteFiles;
    private final MediaAssetRepository assets;
    private final MediaService media;
    private final LearningFiles files;

    public LearningRevisions(LearningRevisionRepository revisions, LearningNoteFileRepository noteFiles, MediaAssetRepository assets,
                             MediaService media, LearningFiles files) {
        this.revisions = revisions;
        this.noteFiles = noteFiles;
        this.assets = assets;
        this.media = media;
        this.files = files;
    }

    public Optional<LearningRevision> pending(long itemId) {
        return revisions.findByItemIdAndStatus(itemId, RevisionStatus.PENDING);
    }

    /** The item's pending revision, created from the live content when there is none yet. */
    @Transactional(propagation = Propagation.MANDATORY)
    public LearningRevision pendingFor(LearningItem item, long userId) {
        return pending(item.getId()).orElseGet(() -> {
            LearningRevision r = new LearningRevision();
            r.setItemId(item.getId());
            r.setTitle(item.getTitle());
            r.setSummary(item.getSummary());
            r.setBodyHtml(item.getBodyHtml());
            r.setVideoUrl(item.getVideoUrl());
            r.setReadingMinutes(item.getReadingMinutes());
            r.setSubmittedBy(userId);
            return revisions.saveAndFlush(r);
        });
    }

    /** Saves new content into a revision (not the item). */
    public void setContent(LearningRevision r, String title, String summary, String body, String video, Integer readingMinutes) {
        r.setTitle(title);
        r.setSummary(summary);
        r.setBodyHtml(body);
        r.setVideoUrl(video);
        r.setReadingMinutes(readingMinutes);
        r.setUpdatedAt(Instant.now());
    }

    /** Puts a stored PDF into a revision, removing the one it replaces. */
    public void setFile(LearningRevision r, LearningFiles.Stored f) {
        if (r.hasFile()) files.deleteAfterCommit(r.getFileStorageKey(), r.getFileThumbnailMediaId());
        r.setFileStorageKey(f.storageKey());
        r.setFileOriginalName(f.originalName());
        r.setFileSizeBytes(f.sizeBytes());
        r.setFilePageCount(f.pageCount());
        r.setFileSha256(f.sha256());
        r.setFileThumbnailMediaId(f.thumbnailMediaId());
        r.setUpdatedAt(Instant.now());
    }

    /** Puts a new cover into a revision, removing the pending one it replaces. */
    public void setCover(LearningRevision r, MediaAsset cover) {
        if (r.getCoverMediaId() != null) assets.findById(r.getCoverMediaId()).ifPresent(media::deleteAsset);
        r.setCoverMediaId(cover == null ? null : cover.getId());
        r.setRemoveCover(false);
        r.setUpdatedAt(Instant.now());
    }

    /** Asks for the live cover to go: drops a pending replacement cover and marks the revision as a removal. */
    public void markCoverRemoval(LearningRevision r) {
        if (r.getCoverMediaId() != null) assets.findById(r.getCoverMediaId()).ifPresent(media::deleteAsset);
        r.setCoverMediaId(null);
        r.setRemoveCover(true);
        r.setUpdatedAt(Instant.now());
    }

    /** Whether the revision still differs from the live item (a revision that was edited back to the live content is dropped). */
    public static boolean sameAsLive(LearningRevision r, LearningItem item) {
        return java.util.Objects.equals(r.getTitle(), item.getTitle()) && java.util.Objects.equals(r.getSummary(), item.getSummary())
                && java.util.Objects.equals(r.getBodyHtml(), item.getBodyHtml()) && java.util.Objects.equals(r.getVideoUrl(), item.getVideoUrl())
                && !r.hasFile() && r.getCoverMediaId() == null && !r.isRemoveCover();
    }

    /** Moves the revision's content (and files) into the live item and closes the revision with the given final status. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(LearningItem item, LearningRevision r, RevisionStatus finalStatus, Long decidedBy, String note) {
        item.setTitle(r.getTitle());
        item.setSummary(r.getSummary());
        item.setBodyHtml(r.getBodyHtml());
        item.setVideoUrl(r.getVideoUrl());
        item.setReadingMinutes(r.getReadingMinutes());
        if (r.hasFile()) {
            LearningFiles.Stored f = new LearningFiles.Stored(r.getFileStorageKey(), r.getFileOriginalName(), r.getFileSizeBytes() == null ? 0 : r.getFileSizeBytes(),
                    r.getFilePageCount(), r.getFileSha256(), r.getFileThumbnailMediaId());
            replaceFile(item, f);
            r.setFileStorageKey(null);
            r.setFileThumbnailMediaId(null);
        }
        if (r.getCoverMediaId() != null) {
            Long old = item.getCoverMediaId();
            item.setCoverMediaId(r.getCoverMediaId());
            r.setCoverMediaId(null);
            if (old != null) assets.findById(old).ifPresent(media::deleteAsset);
        } else if (r.isRemoveCover()) {
            Long old = item.getCoverMediaId();
            item.setCoverMediaId(null);
            r.setRemoveCover(false);
            if (old != null) assets.findById(old).ifPresent(media::deleteAsset);
        }
        item.setUpdatedAt(Instant.now());
        close(r, finalStatus, decidedBy, note);
    }

    /** Closes a revision that will not be applied (rejected by the admin or withdrawn by the author) and removes what it brought. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void discard(LearningRevision r, RevisionStatus finalStatus, Long decidedBy, String note) {
        if (r.hasFile()) {
            files.deleteAfterCommit(r.getFileStorageKey(), r.getFileThumbnailMediaId());
            r.setFileStorageKey(null);
            r.setFileThumbnailMediaId(null);
        }
        if (r.getCoverMediaId() != null) {
            assets.findById(r.getCoverMediaId()).ifPresent(media::deleteAsset);
            r.setCoverMediaId(null);
        }
        r.setRemoveCover(false);
        close(r, finalStatus, decidedBy, note);
    }

    private void close(LearningRevision r, RevisionStatus status, Long decidedBy, String note) {
        r.setStatus(status);
        r.setDecidedBy(decidedBy);
        r.setDecidedAt(Instant.now());
        r.setReviewNote(note);
        r.setUpdatedAt(Instant.now());
    }

    /**
     * Gives the note its file: the first one creates the row, a replacement keeps the row (and so the counters of the item) and counts the
     * replacement. The file and thumbnail it replaces are removed once the transaction has committed.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void replaceFile(LearningItem item, LearningFiles.Stored f) {
        LearningNoteFile row = noteFiles.findById(item.getId()).orElse(null);
        boolean replacing = row != null;
        String oldKey = replacing ? row.getStorageKey() : null;
        Long oldThumb = replacing ? row.getThumbnailMediaId() : null;
        if (row == null) {
            row = new LearningNoteFile();
            row.setItemId(item.getId());
        } else {
            row.setReplacedCount(row.getReplacedCount() + 1);
        }
        row.setStorageKey(f.storageKey());
        row.setOriginalName(f.originalName());
        row.setSizeBytes(f.sizeBytes());
        row.setPageCount(f.pageCount());
        row.setThumbnailMediaId(f.thumbnailMediaId());
        row.setSha256(f.sha256());
        row.setUploadedAt(Instant.now());
        noteFiles.save(row);
        if (replacing) files.deleteAfterCommit(oldKey, oldThumb);
    }
}
