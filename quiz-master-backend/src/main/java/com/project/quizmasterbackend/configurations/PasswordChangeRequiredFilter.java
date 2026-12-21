package com.project.quizmasterbackend.configurations;

import com.project.quizmasterbackend.models.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * After authentication: an account that must change its temporary password may only call POST /api/login,
 * GET /api/me and POST /api/me/password. Everything else is 403 {error:{code:"PASSWORD_CHANGE_REQUIRED"}}.
 */
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

    public static final String CODE = "PASSWORD_CHANGE_REQUIRED";

    private final ApiErrorWriter errors;

    public PasswordChangeRequiredFilter(ApiErrorWriter errors) {
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof User user && user.isMustChangePassword() && !allowed(request)) {
            errors.write(response, HttpStatus.FORBIDDEN, CODE, "You must change your temporary password first");
            return;
        }
        chain.doFilter(request, response);
    }

    static boolean allowed(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return "OPTIONS".equals(method)
                || ("POST".equals(method) && ("/api/login".equals(path) || "/api/me/password".equals(path)))
                || ("GET".equals(method) && "/api/me".equals(path));
    }
}
