package com.example.learning.e2e;

import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.KnowledgePoint;
import com.example.learning.modules.learn.mapper.KnowledgePointMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Connection;
import java.time.LocalDateTime;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 学习路径推荐 E2E 测试
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("学习路径推荐 E2E 测试")
public class LearningPathE2ETest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private SectionMapper sectionMapper;

    @Autowired
    private KnowledgePointMapper knowledgePointMapper;

    @Autowired
    @Qualifier("pgJdbcTemplate")
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void ensureLearningPathSchema() throws Exception {
        try (Connection connection = jdbcTemplate.getDataSource().getConnection()) {
            String product = connection.getMetaData().getDatabaseProductName();
            Assumptions.assumeTrue(product != null && product.toLowerCase().contains("postgres"));
        }

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS knowledge_point (
                id BIGSERIAL PRIMARY KEY,
                section_id BIGINT REFERENCES section(id) ON DELETE CASCADE,
                course_id BIGINT REFERENCES course(id) ON DELETE CASCADE,
                name VARCHAR(255) NOT NULL,
                description TEXT,
                difficulty INTEGER DEFAULT 1 CHECK (difficulty >= 1 AND difficulty <= 5),
                prerequisites BIGINT[] DEFAULT '{}',
                estimated_minutes INTEGER DEFAULT 30,
                tags VARCHAR(500),
                sort INTEGER DEFAULT 0,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """);

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS learning_path (
                id BIGSERIAL PRIMARY KEY,
                user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
                path_type VARCHAR(50) DEFAULT 'AI_RECOMMENDED',
                path_data JSONB NOT NULL,
                total_points INTEGER DEFAULT 0,
                completed_points INTEGER DEFAULT 0,
                ai_reason TEXT,
                ai_confidence DOUBLE PRECISION,
                status VARCHAR(20) DEFAULT 'ACTIVE',
                started_at TIMESTAMP,
                completed_at TIMESTAMP,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """);

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS learning_path_progress (
                id BIGSERIAL PRIMARY KEY,
                path_id BIGINT NOT NULL REFERENCES learning_path(id) ON DELETE CASCADE,
                knowledge_point_id BIGINT REFERENCES knowledge_point(id) ON DELETE SET NULL,
                section_id BIGINT REFERENCES section(id) ON DELETE SET NULL,
                status VARCHAR(20) DEFAULT 'PENDING',
                score INTEGER,
                time_spent_seconds INTEGER DEFAULT 0,
                completed_at TIMESTAMP,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """);
    }

    @Test
    @DisplayName("获取课程学习路径 - 成功")
    void testGetLearningPath_Success() throws Exception {
        User student = createStudentUser();
        Course course = createCourse("E2E-LearningPath-Success");
        Section section = createSection(course.getId(), "第一章");
        KnowledgePoint point = createKnowledgePoint(course.getId(), section.getId(), "知识点A");
        enroll(student.getId(), course.getId());
        try {
            mockMvc.perform(get("/api/learning-paths/course/" + course.getId())
                    .with(user(String.valueOf(student.getId())).authorities(() -> "STUDENT"))
                    .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.courseId").value(course.getId()))
                .andExpect(jsonPath("$.data.path").isArray())
                .andExpect(jsonPath("$.data.path.length()").value(1));
        } finally {
            jdbcTemplate.update("DELETE FROM enroll WHERE user_id=? AND course_id=?", student.getId(), course.getId());
            knowledgePointMapper.deleteById(point.getId());
            sectionMapper.deleteById(section.getId());
            courseMapper.deleteById(course.getId());
            userMapper.deleteById(student.getId());
        }
    }

    @Test
    @DisplayName("获取课程学习路径 - 无知识点时返回空路径")
    void testGetLearningPath_EmptyPath() throws Exception {
        User student = createStudentUser();
        Course course = createCourse("E2E-LearningPath-Empty");
        enroll(student.getId(), course.getId());
        try {
            mockMvc.perform(get("/api/learning-paths/course/" + course.getId())
                    .with(user(String.valueOf(student.getId())).authorities(() -> "STUDENT"))
                    .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.courseId").value(course.getId()))
                .andExpect(jsonPath("$.data.path").isEmpty());
        } finally {
            jdbcTemplate.update("DELETE FROM enroll WHERE user_id=? AND course_id=?", student.getId(), course.getId());
            courseMapper.deleteById(course.getId());
            userMapper.deleteById(student.getId());
        }
    }

    @Test
    @DisplayName("未认证用户无法访问学习路径")
    void testGetLearningPath_Unauthorized() throws Exception {
        mockMvc.perform(get("/api/learning-paths/course/1")
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().is4xxClientError());
    }

    private void enroll(Long userId, Long courseId) {
        jdbcTemplate.update("INSERT INTO enroll(user_id, course_id) VALUES (?, ?)", userId, courseId);
    }

    private User createStudentUser() {
        String stamp = String.valueOf(System.nanoTime());
        User user = new User();
        user.setEmail("learning-path-" + stamp + "@example.com");
        user.setUsername("learning_path_" + stamp);
        user.setRole("STUDENT");
        user.setNickname("Learning Path Tester");
        user.setCreatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return user;
    }

    private Course createCourse(String title) {
        Course course = new Course();
        course.setTitle(title);
        course.setDescription("E2E Test Course");
        course.setCreatedAt(LocalDateTime.now());
        courseMapper.insert(course);
        return course;
    }

    private Section createSection(Long courseId, String title) {
        Section section = new Section();
        section.setCourseId(courseId);
        section.setTitle(title);
        section.setSort(1);
        section.setCreatedAt(LocalDateTime.now());
        sectionMapper.insert(section);
        return section;
    }

    private KnowledgePoint createKnowledgePoint(Long courseId, Long sectionId, String name) {
        KnowledgePoint point = new KnowledgePoint();
        point.setCourseId(courseId);
        point.setSectionId(sectionId);
        point.setName(name);
        point.setDifficulty(2);
        point.setEstimatedMinutes(20);
        point.setSort(1);
        point.setCreatedAt(LocalDateTime.now());
        knowledgePointMapper.insert(point);
        return point;
    }
}
