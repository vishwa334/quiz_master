package com.project.quizmasterbackend.apisec;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;

/** Unit proof: even if the filter object were wired in, with the switch off it hands the very same request and response to the chain and touches nothing. */
class ApiSecurityFilterOffTest {

    @SuppressWarnings("unchecked")
    @Test
    void withTheSwitchOffTheFilterPassesTheSameObjectsAndTouchesNoCollaborator() throws Exception {
        QmSecProperties off = QmSecProperties.defaults();
        SecuritySettings settings = mock(SecuritySettings.class);
        ServerKeyProvider keys = mock(ServerKeyProvider.class);
        ResponseSealer sealer = mock(ResponseSealer.class);
        ClientKeyCache cache = mock(ClientKeyCache.class);
        ReplayStore replay = mock(ReplayStore.class);
        IdempotencyStore idem = mock(IdempotencyStore.class);
        SecurityAuditLog audit = mock(SecurityAuditLog.class);
        QmSecAlerts alerts = mock(QmSecAlerts.class);
        FailureGuard guard = mock(FailureGuard.class);
        ApiSecurityFilter filter = new ApiSecurityFilter(off, settings, keys, sealer, cache, replay, idem, audit, alerts, guard, new com.fasterxml.jackson.databind.ObjectMapper(),
                Clock.systemUTC(), mock(ObjectProvider.class));
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/attempts/5/submit");
        req.addHeader("QM-Sec-Version", "qm-sec/1");
        req.addHeader("Idempotency-Key", "3f1c2a4e-8b7d-4c3e-9a2b-1d2e3f405162");
        req.setContent("{\"a\":1}".getBytes());
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        filter.doFilter(req, res, chain);
        verify(chain).doFilter(req, res);                                  // the very same objects: no wrapper
        verifyNoInteractions(settings, keys, sealer, cache, replay, idem, audit, alerts, guard);
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getHeaderNames()).isEmpty();
        assertThat(res.getContentAsByteArray()).isEmpty();
    }
}
