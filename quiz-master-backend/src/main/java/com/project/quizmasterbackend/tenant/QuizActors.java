package com.project.quizmasterbackend.tenant;

import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.User;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Works out the QuizActor of the current request. A caller with an active organisation in the token acts in it (college
 * admin and creator manage everything of the organisation, a teacher only what they created; a student has no access).
 * A platform ADMIN with no organisation in the token acts for the platform organisation.
 */
@Component
public class QuizActors {

    private final PlatformOrganisation platform;

    public QuizActors(PlatformOrganisation platform) {
        this.platform = platform;
    }

    /** The platform admin acting for the platform organisation whatever the token's organisation is (legacy catalogue endpoints). */
    public QuizActor platform() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        long userId = auth != null && auth.getPrincipal() instanceof User u ? u.getUserId() : 0;
        return new QuizActor(userId, platform.id(), QuizActor.Kind.PLATFORM, true);
    }

    public QuizActor current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) throw new AccessDeniedException("Not authenticated");
        TenantContext ctx = TenantHolder.get();
        long userId = auth.getPrincipal() instanceof User u ? u.getUserId() : ctx == null ? 0 : ctx.userId();
        if (ctx != null && ctx.organisationId() != null) {
            long org = ctx.organisationId();
            if (ctx.has(MembershipRole.COLLEGE_ADMIN)) return new QuizActor(userId, org, QuizActor.Kind.COLLEGE, true);
            if (ctx.has(MembershipRole.TEACHER)) return new QuizActor(userId, org, QuizActor.Kind.COLLEGE, false);
            if (ctx.has(MembershipRole.CREATOR)) return new QuizActor(userId, org, QuizActor.Kind.CREATOR, true);
            throw new AccessDeniedException("Students cannot manage quizzes");
        }
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
        if (admin) return new QuizActor(userId, platform.id(), QuizActor.Kind.PLATFORM, true);
        throw new AccessDeniedException("No active organisation");
    }
}
