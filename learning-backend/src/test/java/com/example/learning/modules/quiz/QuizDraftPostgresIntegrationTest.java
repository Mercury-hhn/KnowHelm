package com.example.learning.modules.quiz;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class QuizDraftPostgresIntegrationTest extends AbstractIntegrationTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TokenService tokens;
    private Long teacherId;
    private Long studentId;
    private Long outsiderId;
    private Long courseId;
    private Long foreignCourseId;
    private Long classId;
    private Long foreignClassId;

    @AfterEach void cleanup() {
        if (courseId != null) {
            jdbc.update("DELETE FROM quiz WHERE course_id = ?", courseId);
            jdbc.update("DELETE FROM course WHERE id = ?", courseId);
        }
        if (foreignCourseId != null) jdbc.update("DELETE FROM course WHERE id = ?", foreignCourseId);
        if (classId != null) jdbc.update("DELETE FROM classroom WHERE id = ?", classId);
        if (foreignClassId != null) jdbc.update("DELETE FROM classroom WHERE id = ?", foreignClassId);
        if (teacherId != null) jdbc.update("DELETE FROM users WHERE id = ?", teacherId);
        if (studentId != null) jdbc.update("DELETE FROM users WHERE id = ?", studentId);
        if (outsiderId != null) jdbc.update("DELETE FROM users WHERE id = ?", outsiderId);
    }

    @Test void jwtDraftPersistsQuestionsAtomicallyAndRejectsInvalidOrUnauthorizedWrites() throws Exception {
        teacherId = jdbc.queryForObject("INSERT INTO users(username,role,created_at) VALUES (?,'TEACHER',now()) RETURNING id",
            Long.class, "quiz_draft_" + UUID.randomUUID());
        studentId = jdbc.queryForObject("INSERT INTO users(username,role,created_at) VALUES (?,'STUDENT',now()) RETURNING id",
            Long.class, "quiz_draft_student_" + UUID.randomUUID());
        outsiderId = jdbc.queryForObject("INSERT INTO users(username,role,created_at) VALUES (?,'TEACHER',now()) RETURNING id",
            Long.class, "quiz_draft_outsider_" + UUID.randomUUID());
        courseId = jdbc.queryForObject("INSERT INTO course(title,teacher_id,status,created_at) VALUES ('Draft fixture',?,1,now()) RETURNING id",
            Long.class, teacherId);
        foreignCourseId = jdbc.queryForObject("INSERT INTO course(title,teacher_id,status,created_at) VALUES ('Foreign fixture',?,1,now()) RETURNING id",
            Long.class, outsiderId);
        long sectionId = jdbc.queryForObject("INSERT INTO section(course_id,title,sort,created_at) VALUES (?,'Source section',1,now()) RETURNING id",
            Long.class, courseId);
        long foreignSectionId = jdbc.queryForObject("INSERT INTO section(course_id,title,sort,created_at) VALUES (?,'Foreign section',1,now()) RETURNING id",
            Long.class, foreignCourseId);
        classId = jdbc.queryForObject("INSERT INTO classroom(name,code,teacher_id,created_at) VALUES ('Draft class',?,?,now()) RETURNING id",
            Long.class, "draft_" + UUID.randomUUID().toString().substring(0, 8), teacherId);
        foreignClassId = jdbc.queryForObject("INSERT INTO classroom(name,code,teacher_id,created_at) VALUES ('Foreign class',?,?,now()) RETURNING id",
            Long.class, "foreign_" + UUID.randomUUID().toString().substring(0, 8), outsiderId);
        Map<String, Object> quiz = Map.of("courseId", courseId, "sectionId", sectionId, "classId", classId,
            "title", "Generated draft", "durationMinutes", 30);
        var questions = List.of(
            Map.of("type", "SINGLE", "content", "A true statement", "options", List.of("正确", "错误"), "answer", "\"A\"", "score", 10),
            Map.of("type", "SHORT", "content", "Explain the answer", "answer", "\"Reference answer\"", "score", 10));
        var request = Map.of("quiz", quiz, "questions", questions);
        var response = mockMvc.perform(post("/api/quizzes/drafts").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", bearer(teacherId, "TEACHER")).content(objectMapper.writeValueAsBytes(request)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.status").value("DRAFT")).andReturn();
        long id = objectMapper.readTree(response.getResponse().getContentAsString()).path("data").path("id").asLong();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM quiz_question WHERE quiz_id = ?", Long.class, id)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT answer::text FROM quiz_question WHERE quiz_id = ? AND type = 'SINGLE'", String.class, id)).isEqualTo("\"A\"");
        assertThat(jdbc.queryForObject("SELECT section_id FROM quiz WHERE id = ?", Long.class, id)).isEqualTo(sectionId);
        assertThat(jdbc.queryForObject("SELECT class_id FROM quiz WHERE id = ?", Long.class, id)).isEqualTo(classId);

        var foreignClassQuiz = new java.util.HashMap<>(quiz);
        foreignClassQuiz.put("classId", foreignClassId);
        mockMvc.perform(post("/api/quizzes/drafts").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", bearer(teacherId, "TEACHER")).content(objectMapper.writeValueAsBytes(Map.of("quiz", foreignClassQuiz, "questions", questions))))
            .andExpect(jsonPath("$.code").value(403));
        var foreignSectionQuiz = new java.util.HashMap<>(quiz);
        foreignSectionQuiz.put("sectionId", foreignSectionId);
        mockMvc.perform(post("/api/quizzes/drafts").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", bearer(teacherId, "TEACHER")).content(objectMapper.writeValueAsBytes(Map.of("quiz", foreignSectionQuiz, "questions", questions))))
            .andExpect(jsonPath("$.code").value(400));

        mockMvc.perform(post("/api/quizzes/drafts").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", bearer(studentId, "STUDENT")).content(objectMapper.writeValueAsBytes(request)))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/quizzes/drafts").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", bearer(outsiderId, "TEACHER")).content(objectMapper.writeValueAsBytes(request)))
            .andExpect(jsonPath("$.code").value(403));
        var invalid = Map.of("quiz", quiz, "questions", List.of(Map.of("type", "SHORT", "content", "Fails after quiz insertion", "score", -1)));
        mockMvc.perform(post("/api/quizzes/drafts").contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", bearer(teacherId, "TEACHER")).content(objectMapper.writeValueAsBytes(invalid)))
            .andExpect(jsonPath("$.code").value(400));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM quiz WHERE course_id = ?", Long.class, courseId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM quiz_question WHERE quiz_id = ?", Long.class, id)).isEqualTo(2);
    }

    private String bearer(long id, String role) {
        User user = new User(); user.setId(id); user.setRole(role);
        return "Bearer " + tokens.generateTokenPair(user).accessToken();
    }
}
