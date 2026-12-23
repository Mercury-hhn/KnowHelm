package com.example.learning.modules.learn;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** PostgreSQL/MockMvc contract for the authenticated course-section progress map. */
class LearnProgressCoursePostgresIntegrationTest extends AbstractIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;

    private long teacher;
    private long student;
    private long otherStudent;
    private long outsider;
    private long course;
    private long emptyCourse;
    private long firstSection;
    private long secondSection;
    private String key;

    @BeforeEach
    void fixture() {
        key = "progress_course_" + UUID.randomUUID();
        teacher = user(key + "_teacher", "TEACHER");
        student = user(key + "_student", "STUDENT");
        otherStudent = user(key + "_other", "STUDENT");
        outsider = user(key + "_outsider", "STUDENT");
        course = course("Progress contract", teacher);
        emptyCourse = course("Empty progress contract", teacher);
        firstSection = section(course, "First section", 1);
        secondSection = section(course, "Second section", 2);
        jdbc.update("INSERT INTO enroll(user_id, course_id, created_at) VALUES (?, ?, now())", student, course);
        jdbc.update("INSERT INTO enroll(user_id, course_id, created_at) VALUES (?, ?, now())", otherStudent, course);
        jdbc.update("INSERT INTO enroll(user_id, course_id, created_at) VALUES (?, ?, now())", student, emptyCourse);
        jdbc.update("INSERT INTO progress(user_id, course_id, section_id, progress, last_learn_at) VALUES (?, ?, ?, ?, now())",
            student, course, firstSection, 40);
        jdbc.update("INSERT INTO progress(user_id, course_id, section_id, progress, last_learn_at) VALUES (?, ?, ?, ?, now())",
            otherStudent, course, firstSection, 100);
        jdbc.update("INSERT INTO progress(user_id, course_id, section_id, progress, last_learn_at) VALUES (?, ?, ?, ?, now())",
            otherStudent, course, secondSection, 0);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM progress WHERE course_id IN (?, ?)", course, emptyCourse);
        jdbc.update("DELETE FROM enroll WHERE course_id IN (?, ?)", course, emptyCourse);
        jdbc.update("DELETE FROM section WHERE course_id IN (?, ?)", course, emptyCourse);
        jdbc.update("DELETE FROM course WHERE id IN (?, ?)", course, emptyCourse);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)", teacher, student, otherStudent, outsider);
    }

    @Test
    void returnsOnlyPrincipalProgressWithMissingSectionsAtZeroAndNoStoreCache() throws Exception {
        var response = mockMvc.perform(get("/api/progress/course/{courseId}", course)
                .header("Authorization", bearer(student)))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "private, no-store"))
            .andReturn();
        String body = response.getResponse().getContentAsString();
        assertThat(body).contains("\"" + firstSection + "\":40");
        assertThat(body).contains("\"" + secondSection + "\":0");
        assertThat(body).doesNotContain("100");
    }

    @Test
    void keepsAccountsIsolatedAndReturnsEmptyMapForCourseWithoutSections() throws Exception {
        var other = mockMvc.perform(get("/api/progress/course/{courseId}", course)
                .header("Authorization", bearer(otherStudent)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(other).contains("\"" + firstSection + "\":100");
        assertThat(other).contains("\"" + secondSection + "\":0");
        assertThat(other).doesNotContain("\"" + firstSection + "\":40");

        jdbc.update("UPDATE progress SET progress = NULL WHERE user_id = ? AND section_id = ?", student, firstSection);
        var unknown = mockMvc.perform(get("/api/progress/course/{courseId}", course)
                .header("Authorization", bearer(student)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(unknown).contains("\"" + firstSection + "\":null");

        var empty = mockMvc.perform(get("/api/progress/course/{courseId}", emptyCourse)
                .header("Authorization", bearer(student)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(empty).contains("\"data\":{}");
    }

    @Test
    void rejectsAnonymousAndNonEnrolledPrincipalsWithForbiddenBusinessCode() throws Exception {
        mockMvc.perform(get("/api/progress/course/{courseId}", course))
            .andExpect(status().isForbidden());

        var denied = mockMvc.perform(get("/api/progress/course/{courseId}", course)
                .header("Authorization", bearer(outsider)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(denied).contains("\"code\":403");
    }

    private String bearer(long userId) {
        User user = new User();
        user.setId(userId);
        user.setRole("STUDENT");
        return "Bearer " + tokens.generateTokenPair(user).accessToken();
    }

    private long user(String username, String role) {
        return jdbc.queryForObject("INSERT INTO users(username, email, role, nickname) VALUES (?, ?, ?, ?) RETURNING id",
            Long.class, username, username + "@example.invalid", role, username);
    }

    private long course(String title, long teacherId) {
        return jdbc.queryForObject("INSERT INTO course(title, teacher_id, status, created_at) VALUES (?, ?, 1, now()) RETURNING id",
            Long.class, title, teacherId);
    }

    private long section(long courseId, String title, int sort) {
        return jdbc.queryForObject("INSERT INTO section(course_id, title, sort, created_at) VALUES (?, ?, ?, now()) RETURNING id",
            Long.class, courseId, title, sort);
    }
}
