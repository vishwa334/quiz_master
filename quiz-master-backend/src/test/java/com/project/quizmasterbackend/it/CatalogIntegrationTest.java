package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Runs against the real PostgreSQL in an isolated schema "it_test" that Flyway cleans and rebuilds.
 * Needs DB_USERNAME, DB_PASSWORD, JWT_SECRET (see run-tests.ps1). Excluded from the plain unit-test run.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username="
})
@AutoConfigureMockMvc
class CatalogIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired org.flywaydb.core.Flyway flyway;

    private JsonNode create(String url, String body) throws Exception {
        String out = mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(out);
    }

    @Test
    @WithMockUser(authorities = "ADMIN")
    void questionDeleteReallyDeletesAndCountFollows() throws Exception {
        long cat = create("/api/category/", "{\"title\":\"IT cat\"}").get("catId").asLong();
        long quiz = create("/api/quiz/", "{\"title\":\"IT quiz\",\"category\":{\"catId\":" + cat + "}}").get("quizId").asLong();
        long q1 = create("/api/question/", "{\"content\":\"a\",\"option1\":\"x\",\"option2\":\"y\",\"answer\":\"option1\",\"quiz\":{\"quizId\":" + quiz + "}}").get("quesId").asLong();
        create("/api/question/", "{\"content\":\"b\",\"option1\":\"x\",\"option2\":\"y\",\"answer\":\"option2\",\"quiz\":{\"quizId\":" + quiz + "}}");

        mvc.perform(delete("/api/question/" + q1)).andExpect(status().isOk());
        mvc.perform(get("/api/question/" + q1)).andExpect(status().isNotFound());
        mvc.perform(get("/api/quiz/" + quiz)).andExpect(jsonPath("$.numOfQuestions").value(1));
    }

    @Test
    @WithMockUser(authorities = "ADMIN")
    void categoryWithQuizzesCannotBeDeleted() throws Exception {
        long cat = create("/api/category/", "{\"title\":\"IT cat 2\"}").get("catId").asLong();
        create("/api/quiz/", "{\"title\":\"IT quiz 2\",\"category\":{\"catId\":" + cat + "}}");
        mvc.perform(delete("/api/category/" + cat)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFLICT"));
    }

    @Test
    @WithMockUser(authorities = "ADMIN")
    void validationAndNotFoundUseStandardErrorShape() throws Exception {
        mvc.perform(post("/api/category/").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fields.title").exists());
        mvc.perform(delete("/api/category/987654")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    @Test
    @WithMockUser(authorities = "USER")
    void studentCannotWriteCatalog() throws Exception {
        mvc.perform(post("/api/category/").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void migrationsApplied() {
        org.assertj.core.api.Assertions.assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("16");
    }
}
