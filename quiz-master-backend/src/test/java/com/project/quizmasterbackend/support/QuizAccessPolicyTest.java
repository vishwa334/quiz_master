package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.support.QuizAccessPolicy.Access;
import com.project.quizmasterbackend.tenant.QuizViewer;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The visibility matrix: every kind of viewer against the four visibilities, on a platform quiz and on a college quiz. */
class QuizAccessPolicyTest {

    static final long PLATFORM = 1, COLLEGE_A = 10, COLLEGE_B = 20, CREATOR_ORG = 30;

    static Quiz quiz(long owner, QuizVisibility visibility, QuizStatus status) {
        Quiz q = new Quiz();
        q.setOwnerOrganisationId(owner);
        q.setVisibility(visibility);
        q.setStatus(status);
        return q;
    }

    static QuizViewer viewer(boolean admin, Long org, MembershipRole... roles) {
        return new QuizViewer(7, admin, org, roles.length == 0 ? Set.of() : Set.of(roles), Set.of());
    }

    static Access decide(Quiz q, QuizViewer v, boolean assigned) {
        return QuizAccessPolicy.decide(q, v, PLATFORM, () -> assigned);
    }

    final QuizViewer assignedStudent = viewer(false, COLLEGE_A, MembershipRole.STUDENT);
    final QuizViewer teacherA = viewer(false, COLLEGE_A, MembershipRole.TEACHER);
    final QuizViewer adminA = viewer(false, COLLEGE_A, MembershipRole.COLLEGE_ADMIN);
    final QuizViewer studentB = viewer(false, COLLEGE_B, MembershipRole.STUDENT);
    final QuizViewer creator = viewer(false, CREATOR_ORG, MembershipRole.CREATOR);
    final QuizViewer platformAdmin = viewer(true, null);
    final QuizViewer plainUser = viewer(false, null);

    @Test
    void collegeQuizVisibilityMatrix() {
        for (QuizVisibility vis : new QuizVisibility[]{QuizVisibility.PUBLIC, QuizVisibility.ORGANISATION, QuizVisibility.PRIVATE}) {
            Quiz q = quiz(COLLEGE_A, vis, QuizStatus.PUBLISHED);
            boolean pub = vis == QuizVisibility.PUBLIC, org = vis == QuizVisibility.ORGANISATION;
            // anonymous
            assertThat(decide(q, null, false)).as("anonymous %s", vis).isEqualTo(pub ? Access.PARTICIPANT : Access.NONE);
            // student assigned / unassigned (same college)
            assertThat(decide(q, assignedStudent, true)).as("assigned student %s", vis).isEqualTo(pub || org ? Access.PARTICIPANT : Access.NONE);
            assertThat(decide(q, assignedStudent, false)).as("unassigned student %s", vis).isEqualTo(pub ? Access.PARTICIPANT : Access.NONE);
            // a student of another college, even "assigned" there
            assertThat(decide(q, studentB, true)).as("other college %s", vis).isEqualTo(pub ? Access.PARTICIPANT : Access.NONE);
            // staff of the owner
            assertThat(decide(q, teacherA, false)).as("teacher %s", vis).isEqualTo(Access.STAFF);
            assertThat(decide(q, adminA, false)).as("college admin %s", vis).isEqualTo(Access.STAFF);
            // a creator, the platform admin and a plain user are outsiders
            assertThat(decide(q, creator, false)).as("creator %s", vis).isEqualTo(pub ? Access.PARTICIPANT : Access.NONE);
            assertThat(decide(q, platformAdmin, false)).as("platform admin %s", vis).isEqualTo(pub ? Access.PARTICIPANT : Access.NONE);
            assertThat(decide(q, plainUser, false)).as("plain user %s", vis).isEqualTo(pub ? Access.PARTICIPANT : Access.NONE);
        }
    }

    @Test
    void platformQuizVisibilityMatrix() {
        for (QuizVisibility vis : new QuizVisibility[]{QuizVisibility.PUBLIC, QuizVisibility.PLATFORM_MEMBERS, QuizVisibility.PRIVATE}) {
            Quiz q = quiz(PLATFORM, vis, QuizStatus.PUBLISHED);
            boolean pub = vis == QuizVisibility.PUBLIC, members = vis == QuizVisibility.PLATFORM_MEMBERS;
            assertThat(decide(q, null, false)).as("anonymous %s", vis).isEqualTo(pub ? Access.PARTICIPANT : Access.NONE);
            for (QuizViewer v : new QuizViewer[]{assignedStudent, teacherA, creator, plainUser}) {
                assertThat(decide(q, v, false)).as("%s %s", v.roles(), vis).isEqualTo(pub || members ? Access.PARTICIPANT : Access.NONE);
            }
            assertThat(decide(q, platformAdmin, false)).as("platform admin %s", vis).isEqualTo(Access.STAFF);
        }
    }

    @Test
    void platformMembersNeverAppliesToANonPlatformQuiz() {
        Quiz q = quiz(COLLEGE_A, QuizVisibility.PLATFORM_MEMBERS, QuizStatus.PUBLISHED);
        assertThat(decide(q, plainUser, false)).isEqualTo(Access.NONE);
        assertThat(decide(q, assignedStudent, true)).isEqualTo(Access.NONE);
    }

    @Test
    void onlyPublishedQuizzesReachParticipantsButStaffSeeEveryState() {
        for (QuizStatus status : new QuizStatus[]{QuizStatus.DRAFT, QuizStatus.ARCHIVED}) {
            Quiz college = quiz(COLLEGE_A, QuizVisibility.ORGANISATION, status);
            assertThat(decide(college, assignedStudent, true)).isEqualTo(Access.NONE);
            assertThat(decide(college, teacherA, false)).isEqualTo(Access.STAFF);
            Quiz platform = quiz(PLATFORM, QuizVisibility.PLATFORM_MEMBERS, status);
            assertThat(decide(platform, plainUser, false)).isEqualTo(Access.NONE);
            assertThat(decide(platform, platformAdmin, false)).isEqualTo(Access.STAFF);
            Quiz pub = quiz(COLLEGE_A, QuizVisibility.PUBLIC, status);
            assertThat(decide(pub, null, false)).isEqualTo(Access.NONE);
        }
    }

    @Test
    void aPaidPublicQuizIsSeenButStartingItWaitsForThePurchaseFlow() {
        // The policy only says who may see it; QuizAccessService.requireCanTake answers 409 PAYMENT_REQUIRED when starting.
        Quiz q = quiz(CREATOR_ORG, QuizVisibility.PUBLIC, QuizStatus.PUBLISHED);
        q.setPricePaise(4900);
        assertThat(decide(q, plainUser, false)).isEqualTo(Access.PARTICIPANT);
        assertThat(decide(q, null, false)).isEqualTo(Access.PARTICIPANT);
        assertThat(decide(q, creator, false)).isEqualTo(Access.STAFF);
    }

    @Test
    void assignmentIsOnlyAskedForAStudentOfTheOwningCollege() {
        Quiz q = quiz(COLLEGE_A, QuizVisibility.ORGANISATION, QuizStatus.PUBLISHED);
        for (QuizViewer v : new QuizViewer[]{plainUser, studentB, creator, platformAdmin}) {
            QuizAccessPolicy.decide(q, v, PLATFORM, () -> {
                throw new AssertionError("no assignment lookup expected");
            });
        }
        assertThat(QuizAccessPolicy.decide(q, null, PLATFORM, () -> {
            throw new AssertionError("no assignment lookup expected");
        })).isEqualTo(Access.NONE);
    }

    @Test
    void windowStatesHaveInclusiveEnds() {
        Quiz q = new Quiz();
        Instant now = Instant.parse("2026-12-18T10:00:00Z");
        assertThat(QuizAccessPolicy.windowState(q, now)).isEqualTo(QuizAccessPolicy.WindowState.AVAILABLE);
        q.setStartsAt(now.plusSeconds(1));
        assertThat(QuizAccessPolicy.windowState(q, now)).isEqualTo(QuizAccessPolicy.WindowState.UPCOMING);
        q.setStartsAt(now);
        q.setEndsAt(now);
        assertThat(QuizAccessPolicy.windowState(q, now)).isEqualTo(QuizAccessPolicy.WindowState.AVAILABLE);
        assertThat(QuizAccessPolicy.windowState(q, now.plusSeconds(1))).isEqualTo(QuizAccessPolicy.WindowState.CLOSED);
    }
}
