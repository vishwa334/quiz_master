package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantHolder;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** The signed-in person of this request (the payment endpoints are all behind a login). */
public final class PaymentAccess {

    private PaymentAccess() {
    }

    public static long userId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof User u) return u.getUserId();
        TenantContext ctx = TenantHolder.get();
        if (ctx != null) return ctx.userId();
        throw new org.springframework.security.access.AccessDeniedException("Not signed in");
    }

    public static boolean admin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
    }
}
