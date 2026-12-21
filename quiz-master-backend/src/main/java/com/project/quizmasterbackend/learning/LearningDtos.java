package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.models.Difficulty;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Request and response shapes of the learning APIs. */
public final class LearningDtos {

    private LearningDtos() {
    }

    /**
     * Create or save an item. On create, "kind" is required. On save (PUT) the content fields (title, summary, bodyHtml, videoUrl,
     * categoryId, tags, difficulty, quizIds) are replaced by what is sent; "visibility", "departmentIds" and "slug" left out mean unchanged.
     * The body is cleaned on the server whatever the editor sent.
     */
    public record Request(LearningKind kind, @Size(max = 200) String title, @Size(max = 500) String summary, String bodyHtml,
                          Long categoryId, List<String> tags, Difficulty difficulty, LearningVisibility visibility,
                          List<Long> departmentIds, List<Long> quizIds, @Size(max = 300) String videoUrl, @Size(max = 80) String slug) {
    }

    public record FileView(String originalName, long sizeBytes, Integer pageCount, String thumbnailUrl, Instant uploadedAt, int replacedCount) {
    }

    /** The edit of a published public item that is waiting for the admin (the live version is the item itself). */
    public record RevisionView(Long id, String title, String summary, String bodyHtml, String videoUrl, Integer readingMinutes,
                               FileView file, String coverUrl, Instant submittedAt, boolean removeCover) {
    }

    public record DepartmentRef(Long id, String name) {
    }

    public record QuizRef(Long id, String title, String slug) {
    }

    /** The full item for its author, a manager of the owning workspace and the platform admin. */
    public record ItemView(Long id, LearningKind kind, LearningOwnerType ownerType, Long organisationId, String ownerName,
                           Long authorUserId, String authorName, String title, String slug, String summary, String bodyHtml,
                           String videoUrl, Long categoryId, String categoryTitle, List<String> tags, String coverUrl, Difficulty difficulty,
                           Integer readingMinutes, LearningVisibility visibility, List<DepartmentRef> departments, List<QuizRef> relatedQuizzes,
                           LearningStatus status, String reviewNote, String takenDownReason, Instant submittedAt, Instant publishedAt,
                           long viewCount, long downloadCount, FileView file, RevisionView pendingRevision, String revisionRejectedNote,
                           boolean needsReview, List<String> allowedVisibility, List<String> allowedActions, String publicPath,
                           Instant createdAt, Instant updatedAt) {
    }

    /** What a list shows for one published item (the public lists, the member feed, the home rows). */
    public record Card(Long id, LearningKind kind, String slug, String title, String summary, Long categoryId, String categoryTitle,
                       List<String> tags, String coverUrl, Difficulty difficulty, Integer readingMinutes, LearningVisibility visibility,
                       String ownerName, String ownerSlug, String authorName, Instant publishedAt, long viewCount, long downloadCount,
                       Integer pageCount, Long sizeBytes, String path) {
    }

    public record CardPage(List<Card> items, String nextCursor) {
    }

    /** One published item for reading. bodyHtml is already cleaned; videoUrl is a YouTube embed address or null. */
    public record Detail(Card card, String bodyHtml, String videoUrl, List<QuizRef> relatedQuizzes, String downloadUrl, String shareUrl) {
    }

    /** The answer of the detail endpoint: the item, or the new slug when an old link was used. */
    public record DetailOrRedirect(Detail detail, String redirectTo) {
    }

    /** A row of the admin's review queue: a new submission (revisionId null) or an edit of a published item. */
    public record ReviewRow(Long itemId, Long revisionId, String type, LearningKind kind, String title, String ownerName, String authorName,
                            LearningVisibility visibility, Instant submittedAt) {
    }

    public record ReviewPage(List<ReviewRow> items, String nextCursor) {
    }

    public record CategoryCount(Long id, String title, Long parentId, long count) {
    }

    /** rowsVisible false: the platform admin hid the learning rows on the home page (the lists are then empty). */
    public record Home(List<CategoryCount> categories, List<Card> latestTutorials, List<Card> latestBlogs, List<Card> popularNotes, boolean rowsVisible) {
    }
}
