package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantHolder;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import com.project.quizmasterbackend.models.MembershipRole;

import java.util.Set;

/**
 * The one place that decides who may read a published item (the SQL of the lists in {@link LearningSearch} follows the same rule).
 * PUBLISHED only, owner organisation ACTIVE; then PUBLIC for everyone, COLLEGE for members of the owning college, DEPARTMENT for
 * members of one of the selected departments and for the college admin. Anything else is the same 404 as an item that does not exist.
 */
@Component
public class LearningAccess {

    /** The caller as a viewer (a visitor who is not signed in is {@link LearningViewer#ANONYMOUS}). */
    public LearningViewer viewer() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) return LearningViewer.ANONYMOUS;
        TenantContext ctx = TenantHolder.get();
        long userId = auth.getPrincipal() instanceof User u ? u.getUserId() : ctx == null ? 0 : ctx.userId();
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
        if (ctx == null || ctx.organisationId() == null) return new LearningViewer(userId, null, false, Set.of(), admin);
        return new LearningViewer(userId, ctx.organisationId(), ctx.has(MembershipRole.COLLEGE_ADMIN), ctx.ownDepartmentIds(), admin);
    }

    /** Whether the viewer may read the item now. {@code ownerActive}: the owning organisation is ACTIVE (a suspended owner's content disappears). */
    public static boolean canRead(LearningItem item, boolean ownerActive, LearningViewer viewer) {
        if (item.getStatus() != LearningStatus.PUBLISHED || !ownerActive) return false;
        return switch (item.getVisibility()) {
            case PUBLIC -> true;
            case COLLEGE -> viewer.memberOf(item.getOrganisationId());
            case DEPARTMENT -> viewer.memberOf(item.getOrganisationId())
                    && (viewer.collegeAdmin() || viewer.inAnyDepartment(item.getDepartmentIds()));
        };
    }
}
