package com.project.quizmasterbackend.configurations;

import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.services.implementation.UserDetailsServiceImpl;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantHolder;
import com.project.quizmasterbackend.tenant.TenantResolver;
import io.jsonwebtoken.JwtException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

@Component
public class JwtRequestFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtRequestFilter.class);

    private final UserDetailsServiceImpl userDetailsService;
    private final JwtUtil jwtUtil;
    private final TenantResolver tenantResolver;

    public JwtRequestFilter(UserDetailsServiceImpl userDetailsService, JwtUtil jwtUtil, TenantResolver tenantResolver) {
        this.userDetailsService = userDetailsService;
        this.jwtUtil = jwtUtil;
        this.tenantResolver = tenantResolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        try {
            final String header = request.getHeader("Authorization");
            if (header != null && header.startsWith("Bearer ")
                    && SecurityContextHolder.getContext().getAuthentication() == null) {
                authenticate(request, header.substring(7));
            }
            filterChain.doFilter(request, response);
        } finally {
            TenantHolder.clear();
        }
    }

    private void authenticate(HttpServletRequest request, String token) {
        try {
            String username = jwtUtil.extractUsername(token);
            UserDetails userDetails = userDetailsService.loadUserByUsername(username);
            if (jwtUtil.validateToken(token, userDetails)) {
                // Platform roles (ADMIN, USER) plus ORG_* for the token's organisation, re-checked in the database.
                TenantContext tenant = tenantResolver.resolve(((User) userDetails).getUserId(), jwtUtil.extractOrganisationId(token));
                Set<GrantedAuthority> authorities = new HashSet<>(userDetails.getAuthorities());
                tenant.authorities().forEach(a -> authorities.add(new SimpleGrantedAuthority(a)));
                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(userDetails, null, authorities);
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(auth);
                TenantHolder.set(tenant);
            }
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException e) {
            log.debug("Rejected JWT: {}", e.getClass().getSimpleName());
        }
    }
}
