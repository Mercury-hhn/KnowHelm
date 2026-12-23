package com.example.learning.ai;

import com.example.learning.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class AiControllerTest extends AbstractIntegrationTest {

    @Autowired
    @Qualifier("pgJdbcTemplate")
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    @WithMockUser(username = "1", authorities = "STUDENT")
    void assistantChatReturnsMockPayloadWhenModelIsMocked() throws Exception {
        seedStudentEnrollment();
        String payload = "{\"courseId\":1,\"message\":\"Help me\"}";
        mockMvc.perform(post("/api/ai/assistant/chat").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(0)))
            .andExpect(jsonPath("$.data.answer", containsString("Mock")))
            .andExpect(jsonPath("$.data.sources", notNullValue()))
            .andExpect(jsonPath("$.data.evidence", notNullValue()));
    }

    @Test
    @Transactional
    @WithMockUser(username = "1", authorities = "TEACHER")
    void quizGenerationReturnsMockQuestionsWhenModelIsMocked() throws Exception {
        seedTeacherOwnedSection();
        String payload = "{\"sectionId\":1,\"types\":[\"choice\"],\"count\":2}";
        mockMvc.perform(post("/api/ai/quiz/generate").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code", is(0)))
            .andExpect(jsonPath("$.data.mock", is(true)))
            .andExpect(jsonPath("$.data.generated", is(2)))
            .andExpect(jsonPath("$.data.evidence", notNullValue()));
    }

    private void seedTeacherOwnedSection() {
        jdbcTemplate.update("""
            INSERT INTO users (id, username, password_hash, role, nickname, created_at)
            VALUES (1, 'ai_controller_teacher', 'noop', 'TEACHER', 'AI controller teacher', now())
            ON CONFLICT (id) DO NOTHING
            """);
        jdbcTemplate.update("""
            INSERT INTO course (id, title, description, teacher_id, status, created_at)
            VALUES (1, 'AI controller course', 'Authorization fixture', 1, 1, now())
            ON CONFLICT (id) DO UPDATE SET teacher_id = 1
            """);
        jdbcTemplate.update("""
            INSERT INTO section (id, course_id, title, sort)
            VALUES (1, 1, 'AI controller section', 1)
            ON CONFLICT (id) DO UPDATE SET course_id = 1
            """);
    }

    private void seedStudentEnrollment() {
        jdbcTemplate.update("""
            INSERT INTO users (id, username, password_hash, role, nickname, created_at)
            VALUES (1, 'ai_controller_student', 'noop', 'STUDENT', 'AI controller student', now())
            ON CONFLICT (id) DO NOTHING
            """);
        jdbcTemplate.update("""
            INSERT INTO course (id, title, description, status, created_at)
            VALUES (1, 'AI controller course', 'Authorization fixture', 1, now())
            ON CONFLICT (id) DO NOTHING
            """);
        jdbcTemplate.update("""
            INSERT INTO enroll (user_id, course_id, created_at)
            VALUES (1, 1, now())
            ON CONFLICT (user_id, course_id) DO NOTHING
            """);
    }

}
