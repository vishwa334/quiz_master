package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.tenant.QuizActor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LearningRulesTest {

    static QuizActor actor(QuizActor.Kind kind, boolean manager) {
        return new QuizActor(1L, 2L, kind, manager);
    }

    @Test
    void whoMayUseWhichVisibility() {
        assertThat(LearningRules.allowedVisibility(actor(QuizActor.Kind.PLATFORM, true))).containsExactly(LearningVisibility.PUBLIC);
        assertThat(LearningRules.allowedVisibility(actor(QuizActor.Kind.CREATOR, true))).containsExactly(LearningVisibility.PUBLIC);
        assertThat(LearningRules.allowedVisibility(actor(QuizActor.Kind.COLLEGE, true))).containsExactlyInAnyOrder(LearningVisibility.COLLEGE, LearningVisibility.DEPARTMENT);
        assertThat(LearningRules.allowedVisibility(actor(QuizActor.Kind.COLLEGE, false))).containsExactly(LearningVisibility.DEPARTMENT);
        assertThat(LearningRules.defaultVisibility(actor(QuizActor.Kind.COLLEGE, true))).isEqualTo(LearningVisibility.COLLEGE);
        assertThat(LearningRules.defaultVisibility(actor(QuizActor.Kind.COLLEGE, false))).isEqualTo(LearningVisibility.DEPARTMENT);
        assertThat(LearningRules.ownerType(actor(QuizActor.Kind.PLATFORM, true))).isEqualTo(LearningOwnerType.PLATFORM);
        assertThat(LearningRules.ownerType(actor(QuizActor.Kind.CREATOR, true))).isEqualTo(LearningOwnerType.CREATOR);
        assertThat(LearningRules.ownerType(actor(QuizActor.Kind.COLLEGE, false))).isEqualTo(LearningOwnerType.COLLEGE);
    }

    @Test
    void onlyPublicCreatorContentNeedsReviewAndOnlyWhileTheSettingIsOn() {
        assertThat(LearningRules.needsReview(LearningOwnerType.CREATOR, LearningVisibility.PUBLIC, true)).isTrue();
        assertThat(LearningRules.needsReview(LearningOwnerType.CREATOR, LearningVisibility.PUBLIC, false)).isFalse();
        assertThat(LearningRules.needsReview(LearningOwnerType.PLATFORM, LearningVisibility.PUBLIC, true)).isFalse();
        assertThat(LearningRules.needsReview(LearningOwnerType.COLLEGE, LearningVisibility.COLLEGE, true)).isFalse();
        assertThat(LearningRules.needsReview(LearningOwnerType.COLLEGE, LearningVisibility.DEPARTMENT, true)).isFalse();
    }

    @Test
    void titleSummaryTagsAndSlugAreCheckedAndTidied() {
        assertThat(LearningRules.title("  A title \n")).isEqualTo("A title");
        assertThatThrownBy(() -> LearningRules.title("  ")).isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> LearningRules.title("x".repeat(201))).isInstanceOf(FieldValidationException.class);
        assertThat(LearningRules.summary(null)).isNull();
        assertThat(LearningRules.summary("  ")).isNull();
        assertThatThrownBy(() -> LearningRules.summary("x".repeat(501))).isInstanceOf(FieldValidationException.class);
        assertThat(LearningRules.tags(List.of(" Algebra ", "algebra", "Linear  Maps", "c-3"))).containsExactly("algebra", "linear maps", "c-3");
        assertThat(LearningRules.tags(null)).isEmpty();
        assertThatThrownBy(() -> LearningRules.tags(List.of("bad_tag!"))).isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> LearningRules.tags(java.util.stream.IntStream.range(0, 11).mapToObj(i -> "t" + i).toList())).isInstanceOf(FieldValidationException.class);
        assertThat(LearningRules.slug("My-Slug-1")).isEqualTo("my-slug-1");
        for (String bad : new String[]{"ab", "-abc", "abc-", "a--b", "has space", "x".repeat(81)}) {
            assertThatThrownBy(() -> LearningRules.slug(bad)).as(bad).isInstanceOf(FieldValidationException.class);
        }
    }

    @Test
    void videoLinksAreYouTubeOnlyAndBecomeEmbedAddresses() {
        String embed = "https://www.youtube.com/embed/dQw4w9WgXcQ";
        assertThat(LearningRules.videoUrl(null)).isNull();
        assertThat(LearningRules.videoUrl(" ")).isNull();
        assertThat(LearningRules.videoUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ")).isEqualTo(embed);
        assertThat(LearningRules.videoUrl("https://youtu.be/dQw4w9WgXcQ")).isEqualTo(embed);
        assertThat(LearningRules.videoUrl("https://www.youtube.com/embed/dQw4w9WgXcQ")).isEqualTo(embed);
        for (String bad : new String[]{"https://vimeo.com/123", "https://evil.example/watch?v=dQw4w9WgXcQ", "javascript:alert(1)", "https://www.youtube.com.evil.example/watch?v=dQw4w9WgXcQ",
                "https://www.youtube.com/watch?v=short"}) {
            assertThatThrownBy(() -> LearningRules.videoUrl(bad)).as(bad).isInstanceOf(FieldValidationException.class);
        }
    }

    @Test
    void downloadNamesAreSafeForHeaders() {
        assertThat(LearningRules.downloadName("Ignored title", "scan.pdf")).isEqualTo("scan.pdf");
        assertThat(LearningRules.downloadName("Maths: Notes / Unit 1", null)).isEqualTo("Maths-Notes-Unit-1.pdf");
        assertThat(LearningRules.downloadName("  ", "My Scan.PDF")).isEqualTo("My-Scan.pdf");
        assertThat(LearningRules.downloadName(null, null)).isEqualTo("note.pdf");
        assertThat(LearningRules.downloadName("..\\..\\evil\r\nX: y", null)).doesNotContain("\r").doesNotContain("\n").doesNotContain("\\").doesNotContain("/").endsWith(".pdf");
        assertThat(LearningRules.fileName("C:\\dir\\notes.pdf")).isEqualTo("notes.pdf");
        assertThat(LearningRules.fileName(null)).isNull();
    }
}
