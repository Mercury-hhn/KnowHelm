package com.example.learning.modules.stats;

import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Real HTTP/JWT/PostgreSQL; no fabricated learner in an empty completion funnel. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"server.address=127.0.0.1", "spring.main.allow-bean-definition-overriding=false"})
@ActiveProfiles("test")
class TeacherCompletionFunnelHttpPostgresIntegrationTest {
    @MockBean ChatModel chatModel;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private long teacher, outsider, student, peer, admin, course, section, secondSection;

    @BeforeEach
    void fixture() {
        String prefix = "teacher_funnel_" + UUID.randomUUID();
        teacher = user(prefix + "_teacher", "TEACHER");
        outsider = user(prefix + "_outsider", "TEACHER");
        student = user(prefix + "_student", "STUDENT");
        peer = user(prefix + "_peer", "STUDENT");
        admin = user(prefix + "_admin", "ADMIN");
        course = jdbc.queryForObject("INSERT INTO course(title, teacher_id, status, created_at) VALUES (?, ?, 1, now()) RETURNING id", Long.class, prefix, teacher);
        section = jdbc.queryForObject("INSERT INTO section(course_id, title, sort) VALUES (?, 'Synthetic first section', 1) RETURNING id", Long.class, course);
        secondSection = jdbc.queryForObject("INSERT INTO section(course_id, title, sort) VALUES (?, 'Synthetic second section', 2) RETURNING id", Long.class, course);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM progress WHERE course_id = ?", course);
        jdbc.update("DELETE FROM section WHERE course_id = ?", course);
        jdbc.update("DELETE FROM course WHERE id = ?", course);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?, ?, ?)", teacher, outsider, student, peer, admin);
    }

    @Test
    void emptyProgressHasNoInventedLearnerAndNoCalculatedRate() throws Exception {
        for (int repeat = 0; repeat < 2; repeat++) {
            JsonNode rows = success(request(teacher));
            assertThat(rows.size()).isEqualTo(2);
            for (JsonNode row : rows) {
                assertThat(row.path("total").asLong()).isZero();
                assertThat(row.path("completed").asLong()).isZero();
                assertThat(row.path("rate").isNull()).isTrue();
            }
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM progress WHERE course_id = ?", Long.class, course)).isZero();
        jdbc.update("DELETE FROM section WHERE course_id = ?", course);
        assertThat(success(request(teacher)).isEmpty()).isTrue();
    }

    @Test
    void partialCompletionUsesDistinctObservedLearnersAndExistingEightyPercentThreshold() throws Exception {
        jdbc.update("INSERT INTO progress(user_id, course_id, section_id, progress) VALUES (?, ?, ?, 80), (?, ?, ?, 79), (?, ?, ?, 100)",
            student, course, section, peer, course, section, student, course, secondSection);
        for (int repeat = 0; repeat < 2; repeat++) {
            JsonNode rows = success(request(teacher));
            assertThat(rows.get(0).path("sectionId").asLong()).isEqualTo(section);
            assertThat(rows.get(1).path("sectionId").asLong()).isEqualTo(secondSection);
            for (JsonNode row : rows) {
                assertThat(row.path("total").asLong()).isEqualTo(2);
                assertThat(row.path("completed").asLong()).isEqualTo(1);
                assertThat(row.path("rate").asLong()).isEqualTo(50);
            }
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM progress WHERE course_id = ?", Long.class, course)).isEqualTo(3);
    }

    @Test
    void keepsExistingTeacherCourseAndRoleBoundaries() throws Exception {
        assertThat(request(outsider).statusCode()).isEqualTo(403);
        assertThat(request(student).statusCode()).isEqualTo(403);
        assertThat(request(0).statusCode()).isEqualTo(403);
        assertThat(success(request(admin)).size()).isEqualTo(2);
    }

    private JsonNode success(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).isZero();
        return body.path("data");
    }

    private HttpResponse<String> request(long actor) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/stats/teacher/completion-funnel?courseId=" + course))
            .timeout(Duration.ofSeconds(15)).GET();
        if (actor != 0) {
            User user = new User(); user.setId(actor);
            user.setRole(actor == student || actor == peer ? "STUDENT" : actor == admin ? "ADMIN" : "TEACHER");
            request.header("Authorization", "Bearer " + tokens.generateTokenPair(user).accessToken());
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private long user(String username, String role) {
        return jdbc.queryForObject("INSERT INTO users(username, role, created_at) VALUES (?, ?, now()) RETURNING id", Long.class, username, role);
    }
}
