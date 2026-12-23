package com.example.learning.modules.dashboard;

import com.example.learning.modules.dashboard.model.DashboardOverviewResponse;
import com.example.learning.modules.dashboard.service.DashboardService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import com.example.learning.modules.dashboard.controller.DashboardController;
import com.example.learning.common.exception.BizException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.cache.CacheManager;
import com.example.learning.config.RedisCacheConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Focused PostgreSQL coverage for dashboard queries and the assignment todo
 * completion boundary. The fixture uses only schema columns that exist in the
 * current V0-V31 migration chain.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.main.allow-bean-definition-overriding=false", "server.address=127.0.0.1"})
@ActiveProfiles("test")
@Import(DashboardPostgresIntegrationTest.ProductionCacheConfiguration.class)
class DashboardPostgresIntegrationTest {
    @Autowired private ObjectMapper objectMapper;
    @MockBean private ChatModel chatModel;
    @LocalServerPort private int port;
    @Autowired private ApplicationContext context;
    // The test profile deliberately excludes RedisCacheConfig. Reuse its exact
    // production factory instead of importing TestConfig's in-memory replacement.
    @TestConfiguration(proxyBeanMethods = false)
    static class ProductionCacheConfiguration {
        @Bean
        CacheManager redisCacheManager(RedisConnectionFactory factory) {
            return new RedisCacheConfig().redisCacheManager(factory);
        }
    }

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private TokenService tokenService;

    private TransactionTemplate transaction;
    private Fixture fixture;

    @BeforeEach
    void createFixture() {
        transaction = new TransactionTemplate(transactionManager);
        fixture = transaction.execute(status -> {
            String key = "dashboard_pg_" + UUID.randomUUID();
            long teacherId = insertUser(key + "_teacher", "TEACHER");
            long studentId = insertUser(key + "_student", "STUDENT");
            long peerId = insertUser(key + "_peer", "STUDENT");
            long outsiderId = insertUser(key + "_outsider", "STUDENT");
            long courseId = jdbc.queryForObject("""
                INSERT INTO course(title, teacher_id, status, created_at)
                VALUES ('Dashboard integration course', ?, 1, now())
                RETURNING id
                """, Long.class, teacherId);
            long sectionId = jdbc.queryForObject("""
                INSERT INTO section(course_id, title, sort, created_at)
                VALUES (?, 'Dashboard section', 1, now())
                RETURNING id
                """, Long.class, courseId);
            jdbc.update("INSERT INTO section(course_id, title, sort, created_at) VALUES (?, 'Unstarted section', 2, now())", courseId);
            jdbc.update("INSERT INTO enroll(user_id, course_id, created_at) VALUES (?, ?, now())",
                studentId, courseId);
            jdbc.update("INSERT INTO enroll(user_id, course_id, created_at) VALUES (?, ?, now())",
                peerId, courseId);
            jdbc.update("""
                INSERT INTO progress(user_id, course_id, section_id, progress, last_learn_at)
                VALUES (?, ?, ?, 70, now())
                """, studentId, courseId, sectionId);
            long assignmentId = jdbc.queryForObject("""
                INSERT INTO assignment(course_id, title, deadline, created_at)
                VALUES (?, 'Dashboard assignment', now() + INTERVAL '3 days', now())
                RETURNING id
                """, Long.class, courseId);

            long studentSessionId = jdbc.queryForObject("""
                INSERT INTO study_session(user_id, course_id, status, start_at, duration_seconds)
                VALUES (?, ?, 'COMPLETED', now(), 120)
                RETURNING id
                """, Long.class, studentId, courseId);
            jdbc.update("""
                INSERT INTO study_session_daily(session_id, stat_date, duration_seconds)
                VALUES (?, ?, 120)
                """, studentSessionId, LocalDate.now());

            long peerSessionId = jdbc.queryForObject("""
                INSERT INTO study_session(user_id, course_id, status, start_at, duration_seconds)
                VALUES (?, ?, 'COMPLETED', now(), 600)
                RETURNING id
                """, Long.class, peerId, courseId);
            jdbc.update("""
                INSERT INTO study_session_daily(session_id, stat_date, duration_seconds)
                VALUES (?, ?, 600)
                """, peerSessionId, LocalDate.now());
            return new Fixture(teacherId, studentId, peerId, outsiderId, courseId, sectionId, assignmentId,
                studentSessionId, peerSessionId);
        });
    }

    @AfterEach
    void removeFixtureData() {
        if (fixture == null) {
            return;
        }
        transaction.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM dashboard_assignment_completion WHERE assignment_id = ?", fixture.assignmentId());
            jdbc.update("DELETE FROM assignment_audit WHERE assignment_id = ?", fixture.assignmentId());
            jdbc.update("DELETE FROM submission WHERE assignment_id = ?", fixture.assignmentId());
            jdbc.update("DELETE FROM assignment WHERE id = ?", fixture.assignmentId());
            jdbc.update("DELETE FROM class_activity_log WHERE course_id = ?", fixture.courseId());
            jdbc.update("DELETE FROM progress WHERE course_id = ?", fixture.courseId());
            jdbc.update("DELETE FROM study_session_daily WHERE session_id IN (?, ?)",
                fixture.studentSessionId(), fixture.peerSessionId());
            jdbc.update("DELETE FROM study_session WHERE id IN (?, ?)",
                fixture.studentSessionId(), fixture.peerSessionId());
            jdbc.update("DELETE FROM enroll WHERE course_id = ?", fixture.courseId());
            jdbc.update("DELETE FROM section WHERE course_id = ?", fixture.courseId());
            jdbc.update("DELETE FROM course WHERE id = ?", fixture.courseId());
            jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)",
                fixture.teacherId(), fixture.studentId(), fixture.peerId(), fixture.outsiderId());
        });
    }

    @Test
    void readsCurrentSchemaAndComputesProgressAndRanking() {
        DashboardOverviewResponse.StatsData stats = dashboardService.getStats(fixture.studentId());

        assertThat(stats.getCourseProgress()).isEqualTo(35.0);
        assertThat(stats.getStudyHours()).isEqualTo(120 / 3600.0);
        assertThat(stats.getStudyHoursChange()).isNull();
        assertThat(stats.getPendingAssignmentsChange()).isNull();
        assertThat(stats.getCourseProgressChange()).isNull();
        assertThat(stats.getRankingChange()).isNull();
        assertThat(stats.getRanking()).isEqualTo(2);
        assertThat(dashboardService.getTodayCourses(fixture.studentId())).isEmpty();
        assertThat(dashboardService.getChartData(fixture.studentId()).getCourseCompletion()).singleElement()
            .satisfies(bucket -> { assertThat(bucket.getName()).isEqualTo("进行中"); assertThat(bucket.getValue()).isEqualTo(1); });

        var recent = dashboardService.getRecentCourses(fixture.studentId());
        assertThat(recent).hasSize(1);
        assertThat(recent.get(0).getProgress()).isEqualTo(35);
    }

    @Test
    void repeatedHomepageCompletionCannotHideUnsubmittedWork() {
        for (int attempt = 0; attempt < 2; attempt++) {
            assertThatThrownBy(() -> dashboardService.completeTodo(fixture.studentId(), fixture.assignmentId()))
                .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(409));
        }
        assertThat(dashboardService.getTodos(fixture.studentId())).singleElement().satisfies(todo -> {
            assertThat(todo.getId()).isEqualTo(fixture.assignmentId());
            assertThat(todo.getCompleted()).isFalse();
            assertThat(todo.getDeadline()).isEqualTo(LocalDate.now().plusDays(3).toString());
        });
        assertThat(dashboardService.getStats(fixture.studentId()).getPendingAssignments()).isEqualTo(1);
        assertNoHomepageWrites();
    }

    @Test
    void noDataHasRealZeroCountsAndUnavailableProgressAndRank() {
        var stats = dashboardService.getStats(fixture.outsiderId());
        assertThat(stats.getStudyHours()).isZero();
        assertThat(stats.getPendingAssignments()).isZero();
        assertThat(stats.getCourseProgress()).isNull();
        assertThat(stats.getRanking()).isNull();
        var chart = dashboardService.getChartData(fixture.outsiderId(), 3);
        assertThat(chart.getWeeklyStudyHours()).hasSize(3).allSatisfy(day -> assertThat(day.getHours()).isZero());
        assertThat(chart.getCourseCompletion()).isEmpty();
        assertThat(dashboardService.getTodos(fixture.outsiderId())).isEmpty();
        assertThat(dashboardService.getRecentCourses(fixture.outsiderId())).isEmpty();
        jdbc.update("DELETE FROM progress WHERE course_id = ?", fixture.courseId());
        jdbc.update("DELETE FROM section WHERE course_id = ?", fixture.courseId());
        assertThat(dashboardService.getStats(fixture.studentId()).getCourseProgress()).isNull();
        assertThat(dashboardService.getRecentCourses(fixture.studentId())).singleElement()
            .satisfies(course -> assertThat(course.getProgress()).isNull());
        assertThat(dashboardService.getChartData(fixture.studentId()).getCourseCompletion()).singleElement()
            .satisfies(bucket -> { assertThat(bucket.getName()).isEqualTo("暂无章节"); assertThat(bucket.getValue()).isEqualTo(1); });
    }

    @Test
    void realHttpUsesUniqueAssemblyAndEnforcesLifecycleAndAccess() throws Exception {
        assertThat(context.containsBean("testEnvironmentGuard")).isTrue();
        assertThat(context.getBean(CacheManager.class)).isInstanceOf(RedisCacheManager.class);
        assertThat(context.getBeansOfType(DashboardController.class)).hasSize(1);
        assertThat(context.getBeansOfType(DashboardService.class)).hasSize(1);
        var mappings = context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class)
            .getHandlerMethods().entrySet().stream()
            .filter(entry -> entry.getValue().getBeanType().equals(DashboardController.class)).toList();
        assertThat(mappings).hasSize(8);
        // Existing SecurityConfig uses Spring's forbidden entry point for absent identity.
        assertThat(request("GET", "/api/dashboard/overview", null, null).statusCode()).isEqualTo(403);
        // JwtAuthenticationFilter initially sends 401, but the real servlet ERROR
        // dispatch to protected /error is rejected with the existing final 403.
        // Assert the observed HTTP boundary, not MockMvc/sendError's intermediate status.
        var invalidIdentity = request("GET", "/api/dashboard/overview", "synthetic-invalid-token", null);
        assertThat(invalidIdentity.statusCode()).isEqualTo(403);
        assertThat(invalidIdentity.body()).doesNotContain("\"data\"", "\"studyHours\"", "\"recentCourses\"",
            "Dashboard integration course");
        assertThat(request("GET", "/api/dashboard/overview", token(fixture.teacherId(), "TEACHER"), null).statusCode()).isEqualTo(403);
        String student = token(fixture.studentId(), "STUDENT");
        var outsiderData = json(request("GET", "/api/dashboard/overview", token(fixture.outsiderId(), "STUDENT"), null)).path("data");
        assertThat(outsiderData.path("stats").path("courseProgress").isNull()).isTrue();
        assertThat(outsiderData.path("stats").path("ranking").isNull()).isTrue();
        assertThat(outsiderData.path("todos").isEmpty()).isTrue();
        assertThat(outsiderData.path("recentCourses").isEmpty()).isTrue();
        var overview = request("GET", "/api/dashboard/overview", student, null);
        assertThat(overview.statusCode()).isEqualTo(200);
        assertThat(overview.headers().firstValue("Cache-Control")).contains("no-store");
        var data = json(overview).path("data");
        assertThat(data.path("stats").path("courseProgress").asDouble()).isEqualTo(35.0);
        assertThat(data.path("stats").path("pendingAssignmentsChange").isNull()).isTrue();
        assertThat(data.path("stats").path("ranking").asInt()).isEqualTo(2);
        assertThat(data.path("todayCourses").isEmpty()).isTrue();
        assertThat(json(request("GET", "/api/dashboard/chart-data?days=3", student, null)).path("data").path("weeklyStudyHours").size()).isEqualTo(3);
        assertThat(request("GET", "/api/dashboard/chart-data?days=0", student, null).statusCode()).isEqualTo(400);
        assertThat(request("GET", "/api/dashboard/chart-data?days=abc", student, null).statusCode()).isEqualTo(400);
        assertThat(request("GET", "/api/dashboard/todos?limit=abc", student, null).statusCode()).isEqualTo(400);
        assertThat(request("GET", "/api/dashboard/todos?limit=51", student, null).statusCode()).isEqualTo(400);
        assertThat(request("GET", "/api/dashboard/recent-courses?limit=0", student, null).statusCode()).isEqualTo(400);
        assertThat(json(request("GET", "/api/dashboard/todos?limit=1", student, null)).path("data").size()).isEqualTo(1);
        String complete = "/api/dashboard/todos/" + fixture.assignmentId() + "/complete";
        for (int attempt = 0; attempt < 2; attempt++) {
            assertThat(request("PUT", complete, student, "").statusCode()).isEqualTo(409);
        }
        assertThat(request("PUT", complete, token(fixture.outsiderId(), "STUDENT"), "").statusCode()).isEqualTo(404);
        assertNoHomepageWrites();
        assertThat(json(request("GET", "/api/dashboard/todos", student, null)).path("data").size()).isEqualTo(1);
        var submitted = request("POST", "/api/submissions", student,
            "assignmentId=" + fixture.assignmentId() + "&content=synthetic+dashboard+submission");
        assertThat(submitted.statusCode()).isEqualTo(200);
        assertThat(json(submitted).path("code").asInt()).isZero();
        assertThat(json(request("GET", "/api/dashboard/todos", student, null)).path("data").isEmpty()).isTrue();
        assertThat(dashboardService.getStats(fixture.studentId()).getPendingAssignments()).isZero();
        assertThat(dashboardService.getStats(fixture.peerId()).getPendingAssignments()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM submission WHERE assignment_id = ?", Long.class, fixture.assignmentId())).isEqualTo(1L);
    }

    @Test
    void historicalHomepageMarkerDoesNotHideOverdueUnsubmittedAssignment() {
        jdbc.update("INSERT INTO dashboard_assignment_completion(user_id, assignment_id, completed_at) VALUES (?, ?, now())",
            fixture.studentId(), fixture.assignmentId());
        jdbc.update("UPDATE assignment SET deadline = ? WHERE id = ?", LocalDate.now().minusDays(1).atStartOfDay(), fixture.assignmentId());
        assertThat(dashboardService.getTodos(fixture.studentId())).singleElement().satisfies(todo -> {
            assertThat(todo.getUrgency()).isEqualTo("overdue");
            assertThat(todo.getCompleted()).isFalse();
        });
        assertThat(dashboardService.getStats(fixture.studentId()).getPendingAssignments()).isEqualTo(1);
    }

    @Test
    void studyWindowsExcludeFutureAndCancelledRowsAndUseAdjacentSevenDayComparison() {
        LocalDate today = LocalDate.now();
        jdbc.update("INSERT INTO study_session_daily(session_id, stat_date, duration_seconds) VALUES (?, ?, 60)",
            fixture.studentSessionId(), today.minusDays(7));
        jdbc.update("INSERT INTO study_session_daily(session_id, stat_date, duration_seconds) VALUES (?, ?, 500)",
            fixture.studentSessionId(), today.plusDays(1));
        jdbc.update("INSERT INTO study_session_daily(session_id, stat_date, duration_seconds) VALUES (?, ?, 500)",
            fixture.studentSessionId(), today.minusDays(14));
        jdbc.update("UPDATE study_session SET status = 'CANCELLED' WHERE id = ?", fixture.peerSessionId());
        var stats = dashboardService.getStats(fixture.studentId());
        assertThat(stats.getStudyHours()).isEqualTo(120 / 3600.0);
        assertThat(stats.getStudyHoursChange()).isEqualTo(100.0);
        assertThat(stats.getRanking()).isEqualTo(1);
        assertThat(stats.getRankingChange()).isEqualTo(0);
        assertThat(dashboardService.getChartData(fixture.studentId()).getWeeklyStudyHours())
            .allSatisfy(day -> assertThat(day.getHours()).isEqualTo(day.getDate().equals(today) ? 120 / 3600.0 : 0.0));
    }

    @Test
    void sameDayDeadlineAndFractionalProgressDoNotPretendUpcomingOrCompleted() {
        LocalDateTime dueAt = LocalDateTime.now().minusMinutes(1);
        jdbc.update("UPDATE assignment SET deadline = ? WHERE id = ?", dueAt, fixture.assignmentId());
        assertThat(dashboardService.getTodos(fixture.studentId())).singleElement().satisfies(todo -> {
            assertThat(todo.getUrgency()).isEqualTo("overdue");
            assertThat(todo.getDeadline()).isEqualTo(dueAt.toLocalDate().toString());
            assertThat(Duration.between(todo.getDueAt(), dueAt).abs().toNanos()).isLessThanOrEqualTo(1000);
        });
        jdbc.update("UPDATE progress SET progress = 99 WHERE user_id = ? AND course_id = ?", fixture.studentId(), fixture.courseId());
        Long otherSection = jdbc.queryForObject("SELECT id FROM section WHERE course_id = ? AND id <> ?", Long.class, fixture.courseId(), fixture.sectionId());
        jdbc.update("INSERT INTO progress(user_id, course_id, section_id, progress) VALUES (?, ?, ?, 100)", fixture.studentId(), fixture.courseId(), otherSection);
        assertThat(dashboardService.getStats(fixture.studentId()).getCourseProgress()).isEqualTo(99.5);
        assertThat(dashboardService.getRecentCourses(fixture.studentId())).singleElement()
            .satisfies(course -> assertThat(course.getProgress()).isEqualTo(99));
        assertThat(dashboardService.getChartData(fixture.studentId()).getCourseCompletion()).singleElement()
            .satisfies(bucket -> assertThat(bucket.getName()).isEqualTo("进行中"));
    }

    private void assertNoHomepageWrites() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM submission WHERE assignment_id = ?", Long.class, fixture.assignmentId())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dashboard_assignment_completion WHERE assignment_id = ?", Long.class, fixture.assignmentId())).isZero();
    }

    private String token(long userId, String role) {
        User user = new User();
        user.setId(userId);
        user.setRole(role);
        return tokenService.generateTokenPair(user).accessToken();
    }

    private JsonNode json(HttpResponse<String> response) throws Exception {
        return objectMapper.readTree(response.body());
    }

    private HttpResponse<String> request(String method, String path, String token, String form) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(15));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (form != null) builder.header("Content-Type", "application/x-www-form-urlencoded");
        builder.method(method, form == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(form));
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private long insertUser(String username, String role) {
        return jdbc.queryForObject("""
            INSERT INTO users(username, role, created_at)
            VALUES (?, ?, now())
            RETURNING id
            """, Long.class, username, role);
    }

    private record Fixture(long teacherId, long studentId, long peerId, long outsiderId, long courseId,
                           long sectionId, long assignmentId, long studentSessionId,
                           long peerSessionId) {
    }
}
