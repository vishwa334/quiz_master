package com.project.quizmasterbackend.it;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** The public verification page is limited per address: 3 checks a minute here, then 429 RATE_LIMITED with a plain message. */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username=",
        "app.public.verify-rate-per-minute=3"
})
@AutoConfigureMockMvc
class PublicVerifyRateLimitIntegrationTest {

    @Autowired MockMvc mvc;

    int status(String address) throws Exception {
        return mvc.perform(get("/api/public/verify/QM-AAAA-BBBB").with(r -> {
            r.setRemoteAddr(address);
            return r;
        })).andReturn().getResponse().getStatus();
    }

    @Test
    void thePublicCheckAnswers429AfterTheLimitAndEachAddressCountsAlone() throws Exception {
        for (int i = 0; i < 3; i++) assertThat(status("10.1.1.1")).isEqualTo(404);
        var res = mvc.perform(get("/api/public/verify/QM-AAAA-BBBB").with(r -> {
            r.setRemoteAddr("10.1.1.1");
            return r;
        })).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getContentAsString()).contains("RATE_LIMITED");
        assertThat(status("10.1.1.2")).as("another address").isEqualTo(404);
    }
}
