package com.example.learning.modules.learn;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.learn.entity.VideoProgress;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.VideoProgressMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class LearnControllerTest extends AbstractIntegrationTest {
    private static final long STUDENT_ID = 3L;
    private static final long PRIMARY_COURSE_ID = 5L;
    private static final long SECONDARY_COURSE_ID = 7L;
    private static final long SECTION_ID = 502L;
    private static final long VIDEO_RESOURCE_ID = 5003L;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EnrollMapper enrollMapper;

    @Autowired
    private ProgressMapper progressMapper;

    @Autowired
    private VideoProgressMapper videoProgressMapper;

    @BeforeEach
    void resetMutableSeedData() {
        upsertFixtureGraph();
        jdbcTemplate.update("DELETE FROM favorite WHERE user_id = ? AND course_id IN (?, ?)",
            STUDENT_ID, PRIMARY_COURSE_ID, SECONDARY_COURSE_ID);
        jdbcTemplate.update("DELETE FROM progress WHERE user_id = ? AND course_id = ?",
            STUDENT_ID, PRIMARY_COURSE_ID);
        enrollMapper.delete(new LambdaQueryWrapper<Enroll>()
            .eq(Enroll::getUserId, STUDENT_ID)
            .in(Enroll::getCourseId, PRIMARY_COURSE_ID, SECONDARY_COURSE_ID));

        videoProgressMapper.delete(new LambdaQueryWrapper<VideoProgress>()
            .eq(VideoProgress::getUserId, STUDENT_ID)
            .eq(VideoProgress::getResourceId, VIDEO_RESOURCE_ID));
        VideoProgress seed = new VideoProgress();
        seed.setUserId(STUDENT_ID);
        seed.setResourceId(VIDEO_RESOURCE_ID);
        seed.setCourseId(PRIMARY_COURSE_ID);
        seed.setCurrentTime(new BigDecimal("980.0"));
        seed.setDuration(new BigDecimal("1440.0"));
        seed.setCompleted(false);
        seed.setUpdatedAt(LocalDateTime.now().minusHours(8));
        videoProgressMapper.insert(seed);

        Enroll enrolled = new Enroll();
        enrolled.setUserId(STUDENT_ID);
        enrolled.setCourseId(PRIMARY_COURSE_ID);
        enrolled.setCreatedAt(LocalDateTime.now().minusDays(1));
        enrollMapper.insert(enrolled);
    }

    private void upsertFixtureGraph() {
        jdbcTemplate.update("""
            INSERT INTO users (id, username, role, nickname, created_at)
            VALUES (?, ?, 'STUDENT', ?, CURRENT_TIMESTAMP)
            ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, username = EXCLUDED.username, nickname = EXCLUDED.nickname
            """, STUDENT_ID, "learn-controller-student", "Learn Controller Student");
        jdbcTemplate.update("""
            INSERT INTO course (id, title, description, status, view_count, enroll_count, created_at)
            VALUES (?, ?, 'Integration test course', 1, 0, 0, CURRENT_TIMESTAMP)
            ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, status = EXCLUDED.status
            """, PRIMARY_COURSE_ID, "Learn Controller Primary Course");
        jdbcTemplate.update("""
            INSERT INTO course (id, title, description, status, view_count, enroll_count, created_at)
            VALUES (?, ?, 'Integration test course', 1, 0, 0, CURRENT_TIMESTAMP)
            ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, status = EXCLUDED.status
            """, SECONDARY_COURSE_ID, "Learn Controller Secondary Course");
        jdbcTemplate.update("""
            INSERT INTO section (id, course_id, title, sort, created_at)
            VALUES (?, ?, 'Fixture Section', 1, CURRENT_TIMESTAMP)
            ON CONFLICT (id) DO UPDATE SET course_id = EXCLUDED.course_id, title = EXCLUDED.title
            """, SECTION_ID, PRIMARY_COURSE_ID);
        jdbcTemplate.update("""
            INSERT INTO resource (id, course_id, section_id, type, url, size, created_at)
            VALUES (?, ?, ?, 'video', '/fixtures/learn-controller.mp4', 1024, CURRENT_TIMESTAMP)
            ON CONFLICT (id) DO UPDATE SET course_id = EXCLUDED.course_id, section_id = EXCLUDED.section_id, type = EXCLUDED.type
            """, VIDEO_RESOURCE_ID, PRIMARY_COURSE_ID, SECTION_ID);
    }

    @Test
    @Transactional
    @WithMockUser(username = "3", authorities = "STUDENT")
    void enrollmentStatusReflectsExistingAndNewEnrollment() throws Exception {
        mockMvc.perform(get("/api/enroll/7/status"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.enrolled").value(false));

        mockMvc.perform(post("/api/enroll/7"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/enroll/7/status"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.enrolled").value(true));

        Long enrollCount = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
            .eq(Enroll::getUserId, STUDENT_ID)
            .eq(Enroll::getCourseId, SECONDARY_COURSE_ID));
        assertThat(enrollCount).isEqualTo(1L);
    }

    @Test
    @Transactional
    @WithMockUser(username = "3", authorities = "STUDENT")
    void updateProgressPersistsLatestValue() throws Exception {
        String payload = "{\"courseId\":5,\"sectionId\":502,\"progress\":80}";
        mockMvc.perform(put("/api/progress").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));

        Progress updated = progressMapper.selectOne(new LambdaQueryWrapper<Progress>()
            .eq(Progress::getUserId, STUDENT_ID)
            .eq(Progress::getCourseId, PRIMARY_COURSE_ID)
            .eq(Progress::getSectionId, SECTION_ID));
        assertThat(updated).isNotNull();
        assertThat(updated.getProgress()).isEqualTo(80);
        assertThat(updated.getLastLearnAt()).isNotNull();
    }

    @Test
    @Transactional
    @WithMockUser(username = "3", authorities = "STUDENT")
    void updateProgressRejectsProgressOver100() throws Exception {
        String payload = "{\"courseId\":5,\"sectionId\":502,\"progress\":101}";
        mockMvc.perform(put("/api/progress").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.msg").value("进度需在 0~100 之间"));
    }

    @Test
    @Transactional
    @WithMockUser(username = "3", authorities = "STUDENT")
    void favoriteAndUnfavoriteCourse() throws Exception {
        mockMvc.perform(post("/api/fav/7"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(delete("/api/fav/7"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    @Transactional
    @WithMockUser(username = "3", authorities = "STUDENT")
    void updateVideoProgressRoundTripsThroughController() throws Exception {
        mockMvc.perform(get("/api/learn/video/5003/progress"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.currentTime").value(980.0))
            .andExpect(jsonPath("$.data.duration").value(1440.0))
            .andExpect(jsonPath("$.data.completed").value(false));

        String payload = """
            {
              "courseId": 5,
              "currentTime": 1440.0,
              "duration": 1440.0,
              "completed": true
            }
            """;
        mockMvc.perform(post("/api/learn/video/5003/progress")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/learn/video/5003/progress"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.currentTime").value(1440.0))
            .andExpect(jsonPath("$.data.duration").value(1440.0))
            .andExpect(jsonPath("$.data.completed").value(true));

        VideoProgress updated = videoProgressMapper.findByUserAndResource(STUDENT_ID, VIDEO_RESOURCE_ID);
        assertThat(updated).isNotNull();
        assertThat(updated.getCourseId()).isEqualTo(PRIMARY_COURSE_ID);
        assertThat(updated.getCompleted()).isTrue();
        assertThat(updated.getCurrentTime()).isEqualByComparingTo("1440.0");
    }
}
