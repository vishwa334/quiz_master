package com.project.quizmasterbackend.reports;

import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Works out the {@link ReportScope} of the current request. With an active organisation in the token the strongest role there decides
 * (college admin, then teacher, then creator, then student); without one the platform ADMIN sees the platform and anybody else sees only
 * their own data.
 */
@Component
public class ReportScopes {

    public ReportScope current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) throw new AccessDeniedException("Not authenticated");
        TenantContext ctx = TenantHolder.get();
        long userId = auth.getPrincipal() instanceof User u ? u.getUserId() : ctx == null ? 0 : ctx.userId();
        if (ctx != null && ctx.organisationId() != null) {
            long org = ctx.organisationId();
            if (ctx.has(MembershipRole.COLLEGE_ADMIN)) return new ReportScope(ReportScope.Kind.COLLEGE_ADMIN, userId, org, Set.of());
            if (ctx.has(MembershipRole.TEACHER)) return new ReportScope(ReportScope.Kind.TEACHER, userId, org, ctx.teacherDepartmentIds());
            if (ctx.has(MembershipRole.CREATOR)) return new ReportScope(ReportScope.Kind.CREATOR, userId, org, Set.of());
            return new ReportScope(ReportScope.Kind.STUDENT, userId, org, Set.of());
        }
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
        if (admin) return new ReportScope(ReportScope.Kind.ADMIN, userId, null, Set.of());
        return new ReportScope(ReportScope.Kind.STUDENT, userId, null, Set.of());
    }
}
