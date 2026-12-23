package com.example.learning.modules.message;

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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import static org.assertj.core.api.Assertions.assertThat;

/** Real HTTP/JWT/PostgreSQL; synthetic messages are inserted by SQL, never sent. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"server.address=127.0.0.1", "spring.main.allow-bean-definition-overriding=false"})
@ActiveProfiles("test")
class MessageHistoryHttpPostgresIntegrationTest {
    @MockBean ChatModel chatModel;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private long owner, peer, outsider, privateId;
    private final List<Long> ids = new ArrayList<>();

    @BeforeEach
    void fixture() {
        String prefix = "message_history_" + UUID.randomUUID();
        owner = user(prefix + "_owner"); peer = user(prefix + "_peer"); outsider = user(prefix + "_outsider");
        ids.clear();
        for (int i = 0; i < 60; i++) {
            ids.add(jdbc.queryForObject("INSERT INTO direct_message(sender_id, receiver_id, content, is_read, created_at) "
                + "VALUES (?, ?, ?, false, TIMESTAMP '2026-10-01 12:00:00') RETURNING id", Long.class,
                i % 2 == 0 ? owner : peer, i % 2 == 0 ? peer : owner, "Synthetic message " + i));
        }
        privateId = jdbc.queryForObject("INSERT INTO direct_message(sender_id, receiver_id, content, is_read, created_at) "
            + "VALUES (?, ?, 'Other account private message', false, TIMESTAMP '2026-10-02 12:00:00') RETURNING id", Long.class, outsider, peer);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM direct_message WHERE sender_id IN (?, ?, ?) OR receiver_id IN (?, ?, ?)",
            owner, peer, outsider, owner, peer, outsider);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", owner, peer, outsider);
    }

    @Test
    void descendingLatestAndEarlierPagesAreStableForEqualTimestamps() throws Exception {
        List<Long> expected = new ArrayList<>(ids); Collections.reverse(expected);
        for (int repeat = 0; repeat < 2; repeat++) {
            assertThat(messageIds(history(owner, "?order=desc&page=1&size=50"))).containsExactlyElementsOf(expected.subList(0, 50));
            assertThat(messageIds(history(owner, "?order=desc&page=2&size=50"))).containsExactlyElementsOf(expected.subList(50, 60));
        }
        assertThat(messageIds(history(owner, "?order=desc&page=3&size=50"))).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM direct_message WHERE sender_id = ? AND receiver_id = ? AND is_read = false",
            Long.class, peer, owner)).isEqualTo(30L);
    }

    @Test
    void omittedOrderPreservesAscendingFirstPageAndExplicitAscendingPagination() throws Exception {
        assertThat(messageIds(history(owner, ""))).containsExactlyElementsOf(ids.subList(0, 50));
        assertThat(messageIds(history(owner, "?order=asc&page=2&size=50"))).containsExactlyElementsOf(ids.subList(50, 60));
        assertThat(messageIds(history(owner, "?page=2147483647&size=100&order=desc"))).isEmpty();
    }

    @Test
    void timestampPrecedesIdAndConversationPreviewActuallyUsesTheLatestMessage() throws Exception {
        jdbc.update("UPDATE direct_message SET created_at = TIMESTAMP '2026-10-03 12:00:00' WHERE id = ?", ids.get(0));
        assertThat(messageIds(history(owner, "?order=desc&size=1"))).containsExactly(ids.get(0));
        JsonNode preview = request(owner, "/api/messages/conversations").path("data").get(0);
        assertThat(preview.path("peerId").asLong()).isEqualTo(peer);
        assertThat(preview.path("lastMessage").asText()).isEqualTo("Synthetic message 0");
        assertThat(preview.path("unread").asInt()).isEqualTo(30);
    }

    @Test
    void authenticationScopesBothDirectionsAndIgnoresSpoofedUserIds() throws Exception {
        assertThat(messageIds(history(owner, "?order=desc&userId=" + outsider))).doesNotContain(privateId).hasSize(50);
        assertThat(messageIds(history(outsider, "?order=desc&userId=" + owner))).containsExactly(privateId);
        assertThat(messageIds(request(outsider, "/api/messages/conversation/" + owner + "?order=desc").path("data"))).isEmpty();
        HttpResponse<String> anonymous = client.send(HttpRequest.newBuilder(uri("/api/messages/conversation/" + peer))
            .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(anonymous.statusCode()).isEqualTo(403);
        assertThat(anonymous.body()).doesNotContain("Synthetic message");
    }

    @Test
    void rejectsInvalidPaginationAndUnlistedSortWithoutMutatingMessages() throws Exception {
        for (String query : List.of("?page=0", "?page=-1", "?size=0", "?size=-1", "?size=101", "?order=random", "?order=DESC", "?order=desc%3BDROP%20TABLE%20direct_message")) {
            assertThat(request(owner, "/api/messages/conversation/" + peer + query).path("code").asInt()).as(query).isEqualTo(400);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM direct_message WHERE sender_id IN (?, ?, ?)", Long.class,
            owner, peer, outsider)).isEqualTo(61L);
    }

    private JsonNode history(long userId, String query) throws Exception {
        JsonNode body = request(userId, "/api/messages/conversation/" + peer + query);
        assertThat(body.path("code").asInt()).isZero();
        assertThat(body.path("data").isArray()).isTrue();
        return body.path("data");
    }
    private List<Long> messageIds(JsonNode rows) {
        return StreamSupport.stream(rows.spliterator(), false).map(row -> row.path("id").asLong()).toList();
    }
    private JsonNode request(long userId, String path) throws Exception {
        User user = new User(); user.setId(userId); user.setRole("STUDENT");
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri(path))
            .header("Authorization", "Bearer " + tokens.generateTokenPair(user).accessToken())
            .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }
    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }
    private long user(String name) {
        return jdbc.queryForObject("INSERT INTO users(username, role, created_at) VALUES (?, 'STUDENT', now()) RETURNING id", Long.class, name);
    }
}
