package com.example.learning.modules.profile;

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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Real HTTP/JWT and PostgreSQL; all accounts and profiles are synthetic and removed. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"server.address=127.0.0.1", "spring.main.allow-bean-definition-overriding=false"})
@ActiveProfiles("test")
class TeacherProfileAuthorizationHttpPostgresIntegrationTest {
    @MockBean ChatModel chatModel;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private long student, teacher, peer, admin;

    @BeforeEach
    void fixture() {
        String prefix = "teacher_profile_auth_" + UUID.randomUUID();
        student = user(prefix + "_student", "STUDENT");
        teacher = user(prefix + "_teacher", "TEACHER");
        peer = user(prefix + "_peer", "TEACHER");
        admin = user(prefix + "_admin", "ADMIN");
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM class_activity_log WHERE user_id IN (?, ?, ?, ?)", student, teacher, peer, admin);
        jdbc.update("DELETE FROM teacher_profile WHERE user_id IN (?, ?, ?, ?)", student, teacher, peer, admin);
        jdbc.update("DELETE FROM user_profile WHERE user_id IN (?, ?, ?, ?)", student, teacher, peer, admin);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)", student, teacher, peer, admin);
    }

    @Test
    void studentAndTeacherCannotReadOthersOrCreateMissingProfiles() throws Exception {
        for (long actor : List.of(student, teacher)) {
            for (int repeat = 0; repeat < 2; repeat++) {
                HttpResponse<String> response = request(actor, "GET", "/api/profile/teacher/" + peer, null);
                assertThat(response.statusCode()).isEqualTo(403);
                assertThat(json.readTree(response.body()).path("code").asInt()).isEqualTo(403);
            }
        }
        assertThat(profileCount(peer)).isZero();
        jdbc.update("INSERT INTO teacher_profile(user_id, teaching_style, preferences, alerts) VALUES (?, 'Synthetic style', 'private preferences', '{}')", peer);
        assertThat(request(student, "GET", "/api/profile/teacher/" + peer, null).statusCode()).isEqualTo(403);
        assertThat(request(teacher, "GET", "/api/profile/teacher/" + peer, null).statusCode()).isEqualTo(403);
    }

    @Test
    void administratorLookupIsReadOnlyAndUsesTheConsumerWhitelist() throws Exception {
        for (long missing : List.of(peer, Long.MAX_VALUE)) {
            for (int repeat = 0; repeat < 2; repeat++) {
                JsonNode body = success(request(admin, "GET", "/api/profile/teacher/" + missing, null));
                assertThat(body.path("data").isNull()).isTrue();
                assertThat(profileCount(missing)).isZero();
            }
        }
        jdbc.update("INSERT INTO teacher_profile(user_id, total_classes, total_learners, teaching_style, focus_tags, highlights, preferences, alerts, assistant_usage) "
            + "VALUES (?, 2, 7, 'Synthetic style', 'synthetic tag', 'Synthetic highlights', 'private preferences', '{}', 'private usage')", peer);
        JsonNode profile = success(request(admin, "GET", "/api/profile/teacher/" + peer, null)).path("data");
        assertThat(profile.path("userId").asLong()).isEqualTo(peer);
        assertThat(profile.path("totalClasses").asInt()).isEqualTo(2);
        assertThat(profile.path("totalLearners").asInt()).isEqualTo(7);
        assertThat(profile.path("teachingStyle").asText()).isEqualTo("Synthetic style");
        assertThat(profile.has("preferences")).isFalse();
        assertThat(profile.has("alerts")).isFalse();
        assertThat(profile.has("assistantUsage")).isFalse();
        assertThat(profile.has("id")).isFalse();
        assertThat(profileCount(peer)).isEqualTo(1);
    }

    @Test
    void studentCannotUseAnyTeacherEndpointAndStudentOwnContractSurvives() throws Exception {
        for (String path : List.of("/api/profile/teacher", "/api/profile/teacher/alerts")) {
            assertThat(request(student, "GET", path, null).statusCode()).isEqualTo(403);
        }
        assertThat(request(student, "POST", "/api/profile/teacher/alerts", "{\"completionThreshold\":72,\"riskThreshold\":24}").statusCode()).isEqualTo(403);
        assertThat(request(student, "POST", "/api/profile/teacher/refresh", null).statusCode()).isEqualTo(403);
        assertThat(profileCount(student)).isZero();
        assertThat(success(request(student, "GET", "/api/profile/me", null)).path("data").path("userId").asLong()).isEqualTo(student);
    }

    @Test
    void teacherAndAdminOwnSettingsPersistWithoutChangingAnotherAccount() throws Exception {
        for (long actor : List.of(teacher, admin)) {
            JsonNode own = success(request(actor, "GET", "/api/profile/teacher", null)).path("data");
            assertThat(own.path("userId").asLong()).isEqualTo(actor);
            assertThat(success(request(actor, "GET", "/api/profile/teacher/alerts", null)).path("data").path("completionThreshold").asDouble()).isEqualTo(80);
            for (int repeat = 0; repeat < 2; repeat++) {
                success(request(actor, "POST", "/api/profile/teacher/alerts?userId=" + peer,
                    "{\"completionThreshold\":72,\"riskThreshold\":24,\"userId\":" + peer + "}"));
            }
            JsonNode settings = success(request(actor, "GET", "/api/profile/teacher/alerts", null)).path("data");
            assertThat(settings.path("completionThreshold").asDouble()).isEqualTo(72);
            assertThat(settings.path("riskThreshold").asDouble()).isEqualTo(24);
            success(request(actor, "POST", "/api/profile/teacher/refresh", null));
            assertThat(profileCount(actor)).isEqualTo(1);
        }
        assertThat(profileCount(peer)).isZero();
    }

    @Test
    void anonymousCannotReadTeacherProfiles() throws Exception {
        assertThat(request(0, "GET", "/api/profile/teacher/" + peer, null).statusCode()).isEqualTo(403);
        assertThat(profileCount(peer)).isZero();
    }

    @Test
    void invalidThresholdsCannotOverwriteSettingsOrRecordSuccessfulChanges() throws Exception {
        success(request(teacher, "POST", "/api/profile/teacher/alerts", "{\"completionThreshold\":72,\"riskThreshold\":24}"));
        String before = jdbc.queryForObject("SELECT alerts FROM teacher_profile WHERE user_id = ?", String.class, teacher);
        long logsBefore = jdbc.queryForObject("SELECT count(*) FROM class_activity_log WHERE user_id = ?", Long.class, teacher);
        for (String invalid : List.of("null", "-0.1", "100.1", "\"NaN\"", "\"Infinity\"", "\"-Infinity\"")) {
            for (String field : List.of("completionThreshold", "riskThreshold")) {
                HttpResponse<String> response = request(teacher, "POST", "/api/profile/teacher/alerts", "{\"" + field + "\":" + invalid + "}");
                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(json.readTree(response.body()).path("code").asInt()).as(field + "=" + invalid).isEqualTo(400);
                assertThat(jdbc.queryForObject("SELECT alerts FROM teacher_profile WHERE user_id = ?", String.class, teacher)).isEqualTo(before);
                assertThat(jdbc.queryForObject("SELECT count(*) FROM class_activity_log WHERE user_id = ?", Long.class, teacher)).isEqualTo(logsBefore);
            }
        }
        JsonNode defaults = success(request(teacher, "POST", "/api/profile/teacher/alerts", "{}")).path("data");
        assertThat(defaults.path("completionThreshold").asDouble()).isEqualTo(80);
        assertThat(defaults.path("riskThreshold").asDouble()).isEqualTo(30);
        JsonNode boundaries = success(request(teacher, "POST", "/api/profile/teacher/alerts", "{\"completionThreshold\":0,\"riskThreshold\":100}")).path("data");
        assertThat(boundaries.path("completionThreshold").asDouble()).isZero();
        assertThat(boundaries.path("riskThreshold").asDouble()).isEqualTo(100);
    }

    private JsonNode success(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).isZero();
        return body;
    }

    private HttpResponse<String> request(long actor, String method, String path, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(15));
        if (actor != 0) {
            User user = new User(); user.setId(actor);
            user.setRole(actor == student ? "STUDENT" : actor == admin ? "ADMIN" : "TEACHER");
            request.header("Authorization", "Bearer " + tokens.generateTokenPair(user).accessToken());
        }
        request.header("Content-Type", "application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private long profileCount(long userId) {
        return jdbc.queryForObject("SELECT count(*) FROM teacher_profile WHERE user_id = ?", Long.class, userId);
    }

    private long user(String username, String role) {
        return jdbc.queryForObject("INSERT INTO users(username, role, created_at) VALUES (?, ?, now()) RETURNING id", Long.class, username, role);
    }
}
