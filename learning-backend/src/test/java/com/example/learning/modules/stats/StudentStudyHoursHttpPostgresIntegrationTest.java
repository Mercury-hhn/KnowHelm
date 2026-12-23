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

/** Real HTTP/JWT/PG regression: progress rows must never manufacture study time. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"server.address=127.0.0.1", "spring.main.allow-bean-definition-overriding=false"})
@ActiveProfiles("test")
class StudentStudyHoursHttpPostgresIntegrationTest {
    @MockBean ChatModel chatModel;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private long student;
    private long peer;
    private long course;

    @BeforeEach
    void fixture() {
        String prefix = "study_hours_" + UUID.randomUUID();
        student = user(prefix + "_student");
        peer = user(prefix + "_peer");
        course = jdbc.queryForObject("INSERT INTO course(title, status, created_at) VALUES (?, 1, now()) RETURNING id",
            Long.class, prefix);
        long section = jdbc.queryForObject("INSERT INTO section(course_id, title, sort) VALUES (?, 'Synthetic section', 1) RETURNING id",
            Long.class, course);
        jdbc.update("INSERT INTO enroll(user_id, course_id, created_at) VALUES (?, ?, now())", student, course);
        jdbc.update("INSERT INTO progress(user_id, course_id, section_id, progress, last_learn_at) VALUES (?, ?, ?, 100, now())",
            student, course, section);
    }

    @AfterEach
    void cleanup() {
        // Only this test's exact generated IDs; no shared fixture or broad prefix deletion.
        jdbc.update("DELETE FROM study_session WHERE user_id IN (?, ?)", student, peer);
        jdbc.update("DELETE FROM progress WHERE course_id = ?", course);
        jdbc.update("DELETE FROM enroll WHERE course_id = ?", course);
        jdbc.update("DELETE FROM section WHERE course_id = ?", course);
        jdbc.update("DELETE FROM course WHERE id = ?", course);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", student, peer);
    }

    @Test
    void completedProgressWithoutTimingHasZeroHoursAcrossRepeatedReads() throws Exception {
        for (int i = 0; i < 2; i++) {
            JsonNode stats = stats(student, "");
            assertThat(stats.path("finished").asLong()).isEqualTo(1);
            assertThat(stats.path("hours").asDouble()).isZero();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM study_session WHERE user_id = ?", Long.class, student)).isZero();
    }

    @Test
    void realTimingIsRoundedOnceAndCancelledOrOtherAccountsDoNotContribute() throws Exception {
        session(student, "COMPLETED", 3600);
        session(student, "ACTIVE", 1800);
        session(student, "CANCELLED", 7200);
        session(peer, "COMPLETED", 7200);
        assertThat(stats(student, "?userId=" + peer).path("hours").asDouble()).isEqualTo(1.5);
        assertThat(stats(peer, "?userId=" + student).path("hours").asDouble()).isEqualTo(2.0);
        assertThat(stats(student, "").path("hours").asDouble()).isEqualTo(1.5);
    }

    @Test
    void emptyAccountHasZeroHoursAndAnonymousRequestsAreDenied() throws Exception {
        JsonNode empty = stats(peer, "");
        assertThat(empty.path("hours").asDouble()).isZero();
        assertThat(empty.path("averageProgress").isNull()).isTrue();
        assertThat(empty.path("cohortAverageProgress").isNull()).isTrue();
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(url(""))
            .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).doesNotContain("\"hours\"");
    }

    @Test
    void recordedZeroProgressIsKnownButMissingObservationIsNot() throws Exception {
        jdbc.update("UPDATE progress SET progress = 0 WHERE user_id = ?", student);
        assertThat(stats(student, "").path("averageProgress").asDouble()).isZero();
        assertThat(stats(student, "").path("averageProgress").isNumber()).isTrue();
        jdbc.update("UPDATE progress SET progress = NULL WHERE user_id = ?", student);
        assertThat(stats(student, "").path("averageProgress").isNull()).isTrue();
        assertThat(stats(student, "").path("cohortAverageProgress").isNull()).isTrue();
    }

    private JsonNode stats(long id, String query) throws Exception {
        User user = new User();
        user.setId(id);
        user.setRole("STUDENT");
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(url(query))
            .header("Authorization", "Bearer " + tokens.generateTokenPair(user).accessToken())
            .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).isZero();
        assertThat(body.path("data").path("hours").isNumber()).isTrue();
        return body.path("data");
    }

    private URI url(String query) {
        return URI.create("http://127.0.0.1:" + port + "/api/stats/my" + query);
    }

    private long user(String name) {
        return jdbc.queryForObject("INSERT INTO users(username, role, created_at) VALUES (?, 'STUDENT', now()) RETURNING id",
            Long.class, name);
    }

    private void session(long id, String status, int seconds) {
        jdbc.update("INSERT INTO study_session(user_id, course_id, status, start_at, duration_seconds) VALUES (?, ?, ?, now(), ?)",
            id, course, status, seconds);
    }
}
