package com.example.learning.modules.classroom;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ClassActivityLogControllerTest extends AbstractIntegrationTest {

    private static final long TEACHER_ID = 98_710L;
    private static final long COURSE_ID = 98_711L;

    @Autowired
    private ClassActivityLogMapper classActivityLogMapper;

    @Autowired
    @Qualifier("pgJdbcTemplate")
    private JdbcTemplate jdbcTemplate;

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    void shouldRejectInvalidTimeRange() throws Exception {
        mockMvc.perform(get("/api/teach/activity/logs")
                .param("courseId", "1")
                .param("start", "2024-01-02T10:00:00")
                .param("end", "2024-01-01T09:00:00"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    @Transactional
    @WithMockUser(username = "98710", authorities = "TEACHER")
    void shouldListActivitiesByCourse() throws Exception {
        jdbcTemplate.update("""
            INSERT INTO users (id, username, role, created_at)
            VALUES (?, 'activity-log-teacher', 'TEACHER', now())
            """, TEACHER_ID);
        jdbcTemplate.update("""
            INSERT INTO course (id, title, teacher_id, status, created_at)
            VALUES (?, 'Activity log test course', ?, 1, now())
            """, COURSE_ID, TEACHER_ID);

        LocalDateTime occurredAt = LocalDateTime.now();
        ClassActivityLog log = new ClassActivityLog();
        log.setCourseId(COURSE_ID);
        log.setActivityType("ASSIGNMENT_PENDING");
        log.setTitle("Pending grading");
        log.setSummary("Homework awaiting review");
        log.setPayload("{\"pendingCount\":2}");
        log.setImportance(1);
        log.setOccurredAt(occurredAt);
        classActivityLogMapper.insert(log);

        mockMvc.perform(get("/api/teach/activity/logs")
                .param("courseId", String.valueOf(COURSE_ID))
                .param("type", "ASSIGNMENT_PENDING")
                .param("start", occurredAt.minusMinutes(1).toString())
                .param("end", occurredAt.plusMinutes(1).toString())
                .param("page", "1")
                .param("size", "10")
                .accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.records[0].courseId").value(COURSE_ID))
            .andExpect(jsonPath("$.data.records[0].payload").value("{\"pendingCount\":2}"));
    }
}
