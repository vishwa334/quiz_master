package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionOption;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DtoExposureTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void userResponseNeverContainsPassword() throws Exception {
        User u = new User();
        u.setUserId(7);
        u.setUsername("alice");
        u.setPassword("$2a$10$hash");
        u.setRoles(Set.of(new Role("USER", "d")));
        String json = mapper.writeValueAsString(UserResponse.from(u));
        assertThat(json).doesNotContain("password").doesNotContain("$2a$");
        assertThat(json).contains("\"userId\":7").contains("\"roleName\":\"USER\"");
    }

    @Test
    void studentQuestionHasNoAnswerField() throws Exception {
        Question q = new Question();
        q.setQuesId(1L);
        q.setContent("2+2?");
        q.getOptions().add(new QuestionOption(q, 1, "4", true));
        q.getOptions().add(new QuestionOption(q, 2, "5", false));
        assertThat(mapper.writeValueAsString(QuestionResponse.forStudent(q, null))).doesNotContain("answer");
        assertThat(mapper.writeValueAsString(QuestionResponse.forAdmin(q, null))).contains("\"answer\":\"option1\"")
                .contains("\"option1\":\"4\"").contains("\"option2\":\"5\"").doesNotContain("option3");
    }

    @Test
    void registerRequestCannotCarryIdRolesOrStatus() throws Exception {
        String body = "{\"username\":\"x\",\"password\":\"p\",\"userId\":1,\"roles\":[{\"roleName\":\"ADMIN\"}],\"active\":false}";
        ObjectMapper lenient = new ObjectMapper().configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        RegisterRequest r = lenient.readValue(body, RegisterRequest.class);
        assertThat(r.getUsername()).isEqualTo("x");
        assertThat(RegisterRequest.class.getDeclaredFields()).extracting("name")
                .doesNotContain("userId", "roles", "active", "isActive");
    }
}
