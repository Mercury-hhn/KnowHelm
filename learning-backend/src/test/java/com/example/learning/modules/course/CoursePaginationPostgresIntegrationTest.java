package com.example.learning.modules.course;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.config.RedisCacheConfig;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real PostgreSQL + MockMvc boundary tests; these are not socket/restart evidence. */
class CoursePaginationPostgresIntegrationTest extends AbstractIntegrationTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TokenService tokens;
    @Autowired private CourseService courses;
    @Autowired private CacheManager caches;
    private String prefix;
    private long teacher;
    private long student;
    private final List<Long> ids = new ArrayList<>();

    @BeforeEach
    void fixture() {
        prefix = "pagination_" + UUID.randomUUID();
        teacher = user(prefix + "_teacher", "TEACHER");
        student = user(prefix + "_student", "STUDENT");
        for (int i = 0; i < 5; i++) ids.add(course("Course " + i, i < 3 ? "math" : "science", 1, i < 3 ? 5 : 10, i));
        course("Draft", "math", 0, 999, 999);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM course WHERE teacher_id = ?", teacher);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", teacher, student);
        caches.getCache(RedisCacheConfig.CACHE_COURSES).clear();
    }

    @Test
    void realSqlPagesAreDistinctStableAndPublishedAcrossIdentities() throws Exception {
        String owner = bearer(teacher, "TEACHER");
        String other = bearer(student, "STUDENT");
        JsonNode first = page(prefix, null, null, 1, 2, owner);
        JsonNode second = page(prefix, null, null, 2, 2, other);
        JsonNode third = page(prefix, null, null, 3, 2, other);
        assertThat(recordIds(first)).containsExactly(ids.get(4), ids.get(3));
        assertThat(recordIds(second)).containsExactly(ids.get(2), ids.get(1));
        assertThat(recordIds(third)).containsExactly(ids.get(0));
        assertThat(first.path("total").asLong()).isEqualTo(5);
        assertThat(second.path("current").asLong()).isEqualTo(2);
        assertThat(second.path("size").asLong()).isEqualTo(2);
        assertThat(page(prefix, null, null, 2, 2, owner)).isEqualTo(second);
        JsonNode beyond = page(prefix, null, null, 4, 2, owner);
        assertThat(recordIds(beyond)).isEmpty();
        assertThat(beyond.path("total").asLong()).isEqualTo(5);
    }

    @Test
    void filtersCountAndHotSortKeepExistingMatchingPolicyAndDeterministicTies() throws Exception {
        String token = bearer(student, "STUDENT");
        // All created_at values tie; hot enroll/view priorities override the id order.
        jdbc.update("UPDATE course SET view_count=10 WHERE id IN (?, ?)", ids.get(0), ids.get(1));
        jdbc.update("INSERT INTO enroll(user_id,course_id) VALUES (?,?),(?,?),(?,?)",
            student, ids.get(0), student, ids.get(1), teacher, ids.get(1));
        assertThat(recordIds(page(prefix, null, "hot", 1, 5, token)))
            .containsExactly(ids.get(1), ids.get(0), ids.get(4), ids.get(3), ids.get(2));
        assertThat(recordIds(page(prefix, null, "HOT", 1, 1, token))).containsExactly(ids.get(1));
        JsonNode tagged = page(prefix, "mat", null, 1, 2, token);
        assertThat(tagged.path("total").asLong()).isEqualTo(3);
        assertThat(recordIds(tagged)).containsExactly(ids.get(2), ids.get(1));
        JsonNode keyword = page(prefix + " Course 1", "math", "anything", 1, 2, token);
        assertThat(recordIds(keyword)).containsExactly(ids.get(1));
        assertThat(keyword.path("total").asLong()).isEqualTo(1);
        JsonNode empty = page(prefix + " missing", null, null, 1, 2, token);
        assertThat(empty.path("total").asLong()).isZero();
        assertThat(recordIds(empty)).isEmpty();
        JsonNode injection = page(prefix + "' OR 1=1 --", null, null, 1, 2, token);
        assertThat(injection.path("total").asLong()).isZero();
        assertThat(recordIds(injection)).isEmpty();
    }

    @Test
    void sizeDefaultsCapsAndPageBoundsPreventNegativeOrOverflowOffsets() throws Exception {
        String token = bearer(student, "STUDENT");
        for (long size : new long[]{0, -1, Long.MIN_VALUE}) {
            JsonNode result = page(prefix, null, null, 1, size, token);
            assertThat(result.path("size").asLong()).isEqualTo(20);
            assertThat(recordIds(result)).hasSize(5);
        }
        assertThat(page(prefix, null, null, 1, Long.MAX_VALUE, token).path("size").asLong()).isEqualTo(100);
        assertThat(recordIds(page(prefix, null, null, Long.MAX_VALUE, 1, token))).isEmpty();
        for (long invalidPage : new long[]{0, -1, Long.MIN_VALUE, Long.MAX_VALUE}) {
            mockMvc.perform(get("/api/courses").header("Authorization", token)
                    .param("kw", prefix).param("page", Long.toString(invalidPage)).param("size", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(400));
        }
    }

    @Test
    void unfilteredCachedResponsesHaveRealTotalsAndRespectLimits() {
        long expected = jdbc.queryForObject("SELECT count(*) FROM course WHERE status=1", Long.class);
        var first = courses.queryCourses(null, null, "newest", 1, 1);
        var second = courses.queryCourses(null, null, "newest", 2, 1);
        assertThat(first.getTotal()).isEqualTo(expected);
        assertThat(first.getRecords()).hasSize(1);
        assertThat(second.getRecords()).hasSize(1);
        assertThat(first.getRecords().get(0).getId()).isNotEqualTo(second.getRecords().get(0).getId());
        assertThat(courses.queryCourses(null, null, "newest", 1, 1).getRecords().get(0).getId())
            .isEqualTo(first.getRecords().get(0).getId());
    }

    private JsonNode page(String kw, String tag, String sort, long page, long size, String token) throws Exception {
        var request = get("/api/courses").header("Authorization", token)
            .param("kw", kw).param("page", Long.toString(page)).param("size", Long.toString(size));
        if (tag != null) request.param("tag", tag);
        if (sort != null) request.param("sort", sort);
        var result = mockMvc.perform(request).andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0)).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private List<Long> recordIds(JsonNode page) {
        List<Long> result = new ArrayList<>();
        page.path("records").forEach(row -> result.add(row.path("id").asLong()));
        return result;
    }

    private long user(String name, String role) {
        return jdbc.queryForObject("INSERT INTO users(email,username,role,nickname,created_at) VALUES (?,?,?,?,now()) RETURNING id",
            Long.class, name + "@example.invalid", name, role, name);
    }

    private long course(String title, String tag, int status, int enroll, int views) {
        return jdbc.queryForObject("""
            INSERT INTO course(title,tags,status,teacher_id,enroll_count,view_count,created_at)
            VALUES (?,?,?,?,?,?,'2026-01-02 03:04:05') RETURNING id
            """, Long.class, prefix + " " + title, tag, status, teacher, enroll, views);
    }

    private String bearer(long id, String role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        return "Bearer " + tokens.generateTokenPair(user).accessToken();
    }
}
