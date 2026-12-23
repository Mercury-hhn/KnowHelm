package com.example.learning.modules.notification;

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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"server.address=127.0.0.1", "spring.main.allow-bean-definition-overriding=false"})
@ActiveProfiles("test")
class NotificationHttpPostgresIntegrationTest {
    @MockBean ChatModel chatModel;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private long student, peer, first, second, foreign;

    @BeforeEach
    void fixture() {
        String prefix = "notice_http_" + UUID.randomUUID();
        student = user(prefix + "_student");
        peer = user(prefix + "_peer");
        first = notice(student, false);
        second = notice(student, false);
        notice(student, true);
        foreign = notice(peer, false);
    }
    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM notification WHERE user_id IN (?, ?)", student, peer);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", student, peer);
    }

    @Test
    void unreadAndMissedUseMappedBooleanColumnAndPrincipal() throws Exception {
        assertThat(ok(request(student, "GET", "/history")).size()).isEqualTo(3);
        assertThat(ok(request(student, "GET", "/unread-count?userId=" + peer)).path("count").asLong()).isEqualTo(2);
        JsonNode missed = ok(request(student, "GET", "/missed"));
        assertThat(missed.size()).isEqualTo(2);
        for (JsonNode item : missed) {
            assertThat(item.path("id").asLong()).isIn(first, second);
            assertThat(item.path("read").asBoolean()).isFalse();
        }
        assertThat(ok(request(peer, "GET", "/unread-count?userId=" + student)).path("count").asLong()).isEqualTo(1);
        assertThat(ok(request(peer, "GET", "/history?limit=1")).size()).isEqualTo(1);
        assertThat(request(0, "GET", "/unread-count").statusCode()).isEqualTo(403);
    }

    @Test
    void readIsIdempotentAndReadAllDoesNotAffectAnotherAccount() throws Exception {
        ok(request(student, "PUT", "/" + first + "/read"));
        var readAt = jdbc.queryForObject("SELECT read_at FROM notification WHERE id = ?", java.sql.Timestamp.class, first);
        ok(request(student, "PUT", "/" + first + "/read"));
        assertThat(jdbc.queryForObject("SELECT read_at FROM notification WHERE id = ?", java.sql.Timestamp.class, first)).isEqualTo(readAt);
        assertThat(ok(request(student, "GET", "/unread-count")).path("count").asLong()).isEqualTo(1);
        ok(request(student, "PUT", "/mark-all-read"));
        ok(request(student, "PUT", "/read-all"));
        assertThat(ok(request(student, "GET", "/unread-count")).path("count").asLong()).isZero();
        assertThat(ok(request(student, "GET", "/missed")).isEmpty()).isTrue();
        assertThat(ok(request(peer, "GET", "/unread-count")).path("count").asLong()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT is_read FROM notification WHERE id = ?", Boolean.class, foreign)).isFalse();
    }

    @Test
    void foreignOrMissingWritesRejectWithoutFalseSuccessAndOwnerDeleteIsDurable() throws Exception {
        rejected(request(student, "PUT", "/" + foreign + "/read"), 404);
        rejected(request(student, "DELETE", "/" + foreign), 404);
        assertThat(jdbc.queryForObject("SELECT is_read FROM notification WHERE id = ?", Boolean.class, foreign)).isFalse();
        ok(request(student, "DELETE", "/" + first));
        rejected(request(student, "DELETE", "/" + first), 404);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification WHERE id = ?", Long.class, first)).isZero();
        ok(request(student, "DELETE", "/clear"));
        ok(request(student, "DELETE", "/clear"));
        assertThat(ok(request(student, "GET", "/history")).isEmpty()).isTrue();
        assertThat(ok(request(student, "GET", "/unread-count")).path("count").asLong()).isZero();
        assertThat(ok(request(peer, "GET", "/history")).size()).isEqualTo(1);
    }

    private HttpResponse<String> request(long id, String method, String suffix) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/notifications" + suffix))
            .timeout(Duration.ofSeconds(10)).method(method, HttpRequest.BodyPublishers.noBody());
        if (id != 0) {
            User user = new User(); user.setId(id); user.setRole("STUDENT");
            request.header("Authorization", "Bearer " + tokens.generateTokenPair(user).accessToken());
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
    private JsonNode ok(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).isZero();
        return body.path("data");
    }
    private void rejected(HttpResponse<String> response, int code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200); // Existing BizException envelope contract.
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).isEqualTo(code);
        assertThat(body.path("data").isNull() || body.path("data").isMissingNode()).isTrue();
    }
    private long user(String name) {
        return jdbc.queryForObject("INSERT INTO users(username,role,created_at) VALUES (?, 'STUDENT', now()) RETURNING id", Long.class, name);
    }
    private long notice(long owner, boolean read) {
        return jdbc.queryForObject("INSERT INTO notification(user_id,type,title,content,is_read,created_at) VALUES (?, 'SYSTEM', 'Synthetic notice', 'Owned synthetic content', ?, now()) RETURNING id", Long.class, owner, read);
    }
}
