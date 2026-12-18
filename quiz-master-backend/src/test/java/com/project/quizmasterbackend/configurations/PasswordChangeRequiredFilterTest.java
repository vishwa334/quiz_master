package com.project.quizmasterbackend.configurations;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.models.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordChangeRequiredFilterTest {

    private final PasswordChangeRequiredFilter filter = new PasswordChangeRequiredFilter(new ApiErrorWriter(new ObjectMapper()));

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletResponse call(String method, String path, boolean mustChange) throws Exception {
        User u = new User();
        u.setUsername("t");
        u.setMustChangePassword(mustChange);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, List.of()));
        MockHttpServletRequest req = new MockHttpServletRequest(method, path);
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(req, res, chain);
        return res;
    }

    @Test
    void blocksEverythingElseWithPasswordChangeRequired() throws Exception {
        MockHttpServletResponse res = call("GET", "/api/quiz/", true);
        assertThat(res.getStatus()).isEqualTo(403);
        assertThat(res.getContentAsString()).contains("PASSWORD_CHANGE_REQUIRED");
        assertThat(call("POST", "/api/org/departments", true).getStatus()).isEqualTo(403);
        assertThat(call("POST", "/api/auth/switch-organisation", true).getStatus()).isEqualTo(403);
    }

    @Test
    void allowsLoginMeAndPasswordChange() throws Exception {
        assertThat(call("POST", "/api/login", true).getStatus()).isEqualTo(200);
        assertThat(call("GET", "/api/me", true).getStatus()).isEqualTo(200);
        assertThat(call("POST", "/api/me/password", true).getStatus()).isEqualTo(200);
    }

    @Test
    void doesNotAffectNormalAccounts() throws Exception {
        assertThat(call("GET", "/api/quiz/", false).getStatus()).isEqualTo(200);
    }
}
