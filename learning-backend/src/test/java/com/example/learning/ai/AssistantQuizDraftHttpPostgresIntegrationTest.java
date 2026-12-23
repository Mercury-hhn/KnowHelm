package com.example.learning.ai;

import com.example.learning.config.RedisCacheConfig;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Real socket/PG assistant draft flow; only the external ChatModel is stubbed. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.main.allow-bean-definition-overriding=false", "server.address=127.0.0.1",
    "ai.mock-enabled=false", "ai.timeout-millis=30000", "knowledge-graph.search.keyword-fallback-enabled=true", "rag.search.enabled=false", "spring.ai.openai.chat.enabled=false",
    "spring.ai.openai.embedding.enabled=false"})
@ActiveProfiles("test")
@Import(AssistantQuizDraftHttpPostgresIntegrationTest.CacheConfiguration.class)
class AssistantQuizDraftHttpPostgresIntegrationTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class CacheConfiguration {
        @Bean CacheManager redisCacheManager(RedisConnectionFactory factory) {
            return new RedisCacheConfig().redisCacheManager(factory);
        }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper mapper;
    @Autowired TokenService tokens;
    @MockBean ChatModel model;
    @LocalServerPort int port;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String unique = "quiz_draft_" + UUID.randomUUID().toString().replace("-", "");
    private final AtomicInteger calls = new AtomicInteger();

    private long owner, outsider, teacher, course, section, session, entity;
    private String ownerAuth, outsiderAuth;
    private final AtomicReference<String> responseMode = new AtomicReference<>("valid");
    private CountDownLatch entered, release;

    @BeforeEach
    void fixture() throws Exception {
        owner = user("owner"); outsider = user("outsider"); teacher = user("teacher");
        jdbc.update("UPDATE users SET role='TEACHER' WHERE id=?", teacher);
        course = jdbc.queryForObject("INSERT INTO course(title,description,teacher_id,status,created_at) VALUES(?,'draft',?,1,now()) RETURNING id", Long.class, unique, teacher);
        section = jdbc.queryForObject("INSERT INTO section(course_id,title,sort,created_at) VALUES(?, 'Evidence section', 1, now()) RETURNING id", Long.class, course);
        entity = jdbc.queryForObject("INSERT INTO knowledge_entity(course_id,section_id,name,type,description,importance) VALUES(?,?,'Evidence','CONCEPT','A queue processes the first enqueued item first; a stack processes the last pushed item first.',1) RETURNING id", Long.class, course, section);
        jdbc.update("INSERT INTO enroll(user_id,course_id,created_at) VALUES(?,?,now()),(?,?,now())", owner, course, outsider, course);
        ownerAuth = token(owner); outsiderAuth = token(outsider);
        session = request("POST", "/api/ai/assistant/sessions", ownerAuth,
            Map.of("courseId", course, "title", unique, "messages", List.of())).path("data").path("id").asLong();
        assertThat(session).isPositive();
        when(model.call(any(Prompt.class))).thenAnswer(invocation -> {
            calls.incrementAndGet();
            String text = invocation.getArgument(0, Prompt.class).getInstructions().stream().map(m -> m.getText()).reduce("", (a,b) -> a + b);
            if (!text.contains("\u8bc1\u636e=")) return new ChatResponse(List.of(new Generation(new AssistantMessage("Ordinary chat response"))));
            JsonNode evidence = mapper.readTree(text.substring(text.indexOf("\u8bc1\u636e=") + 3));
            String citation = evidence.get(0).path("evidenceId").asText();
            if (entered != null) { entered.countDown(); assertThat(release.await(15, TimeUnit.SECONDS)).isTrue(); }
            Map<String,Object> question = new LinkedHashMap<>(Map.of(
                "type", "choice", "stem", "Which structure processes the first enqueued item first?",
                "options", List.of("A. Queue", "B. Stack"), "answer", "A",
                "explanation", "The source defines the queue order as first in, first out.", "citationIds", List.of(citation)));
            switch (responseMode.get()) {
                case "bad-citation" -> question.put("citationIds", List.of("invented-source"));
                case "bad-options" -> question.put("options", List.of("A", "B"));
                case "bad-text" -> question.put("answer", Map.of("secret", "invalid"));
                case "extra" -> question.put("publish", true);
            }
            String body = mapper.writeValueAsString(Map.of("questions", List.of(question)));
            if ("bad-json".equals(responseMode.get())) body = "not JSON " + body;
            return new ChatResponse(List.of(new Generation(new AssistantMessage(body))));
        });
    }

    @AfterEach
    void cleanupFixture() {
        if (release != null) release.countDown();
        if (course == 0) return;
        jdbc.update("DELETE FROM ai_assistant_saved_asset WHERE course_id=?", course);
        jdbc.update("DELETE FROM ai_assistant_memory WHERE user_id IN (?,?)", owner, outsider);
        jdbc.update("DELETE FROM ai_assistant_session WHERE user_id IN (?,?)", owner, outsider);
        jdbc.update("DELETE FROM knowledge_entity WHERE course_id=?", course);
        jdbc.update("DELETE FROM enroll WHERE course_id=?", course);
        jdbc.update("DELETE FROM section WHERE course_id=?", course);
        jdbc.update("DELETE FROM course WHERE id=?", course);
        jdbc.update("DELETE FROM users WHERE id IN (?,?,?)", owner, outsider, teacher);
    }

    @Test
    void productionDraftTurnCanBeSavedAndIsIdempotent() throws Exception {
        Map<String,Object> payload = payload("first");
        JsonNode first = generate(payload);
        assertThat(first.path("code").asInt()).as(first.toString()).isZero();
        JsonNode data = first.path("data");
        assertThat(data.path("kind").asText()).isEqualTo("QUIZ_DRAFT");
        assertThat(data.path("status").asText()).isEqualTo("PERSISTED");
        assertThat(data.path("questions").size()).isEqualTo(1);
        long turnId = data.path("turnId").asLong();
        assertThat(calls).hasValue(1);
        assertThat(jdbc.queryForObject("SELECT status FROM ai_assistant_turn WHERE id=?", String.class, turnId)).isEqualTo("PERSISTED");
        JsonNode replay = generate(payload);
        assertThat(replay.path("code").asInt()).isZero();
        assertThat(replay.path("data").path("turnId").asLong()).isEqualTo(turnId);
        assertThat(calls).hasValue(1);
        Map<String,Object> save = Map.of("sourceTurnId", turnId, "kind", "QUESTION_BANK_DRAFT", "title", "Saved draft");
        JsonNode saved = requestWithHeader("POST", endpoint("/saved-assets"), ownerAuth, save, unique);
        assertThat(saved.path("code").asInt()).isZero();
        assertThat(saved.path("data").path("status").asText()).isEqualTo("DRAFT");
        assertThat(requestWithHeader("POST", endpoint("/saved-assets"), ownerAuth, save, unique).path("data").path("id")).isEqualTo(saved.path("data").path("id"));
        assertThat(requestWithHeader("POST", endpoint("/saved-assets"), outsiderAuth, save, unique).path("code").asInt()).isEqualTo(404);
        JsonNode detail = request("GET", endpoint(""), ownerAuth, null);
        assertThat(detail.path("data").path("messages").get(1).path("turnId").asLong()).isEqualTo(turnId);
        String evidenceId = data.path("evidence").get(0).path("evidenceId").asText();
        assertThat(detail.path("data").path("messages").get(1).path("evidence").get(0).path("evidenceId").asText()).isEqualTo(evidenceId);
        jdbc.update("DELETE FROM knowledge_entity WHERE id=?", entity);
        JsonNode missing = request("GET", endpoint(""), ownerAuth, null).path("data").path("messages").get(1).path("evidence").get(0);
        assertThat(missing.path("evidenceId").asText()).isEqualTo(evidenceId);
        assertThat(missing.path("valid").asBoolean()).isFalse();
        assertThat(missing.path("invalidReason").asText()).isEqualTo("KNOWLEDGE_ENTITY_MISSING");
        noPublishedWork();
    }

    @Test
    void requestFingerprintAndOwnerCannotBeChanged() throws Exception {
        Map<String,Object> original = payload("fingerprint");
        assertThat(generate(original).path("code").asInt()).isZero();
        for (String field : List.of("count", "type", "difficulty", "topic")) {
            Map<String,Object> altered = new LinkedHashMap<>(original);
            altered.put(field, switch(field) { case "count" -> 2; case "type" -> "text"; case "difficulty" -> "hard"; default -> "changed"; });
            assertThat(generate(altered).path("code").asInt()).isEqualTo(409);
        }
        assertThat(request("POST", endpoint("/quiz-drafts"), outsiderAuth, payload("foreign")).path("code").asInt()).isEqualTo(404);
        Map<String,Object> badSection = payload("bad-section"); badSection.put("sectionId", -1);
        assertThat(generate(badSection).path("code").asInt()).isEqualTo(404);
        JsonNode chatConflict = request("POST", "/api/ai/assistant/chat", ownerAuth,
            Map.of("courseId", course, "sessionId", session, "turnId", original.get("requestId"), "message", "Evidence"));
        assertThat(chatConflict.path("code").asInt()).isEqualTo(409);
        assertThat(calls).hasValue(1);
        noPublishedWork();
    }

    @Test
    void sectionTitlesCannotServeAsAnswerEvidence() throws Exception {
        jdbc.update("DELETE FROM knowledge_entity WHERE id=?", entity);
        JsonNode response = generate(payload("weak-evidence"));
        assertThat(response.path("code").asInt()).isEqualTo(409);
        assertThat(response.path("msg").asText()).isEqualTo("ASSISTANT_QUIZ_DRAFT_EVIDENCE_REQUIRED");
        assertThat(calls).hasValue(0);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_assistant_turn WHERE session_id=? AND status='PERSISTED'", Integer.class, session)).isZero();
    }

    @Test
    void invalidModelOutputCannotBecomeAReplayableDraft() throws Exception {
        for (String mode : List.of("bad-citation", "bad-options", "bad-text", "extra", "bad-json")) {
            responseMode.set(mode);
            Map<String,Object> payload = payload(mode);
            assertThat(generate(payload).path("code").asInt()).isEqualTo(409);
            assertThat(jdbc.queryForObject("SELECT status FROM ai_assistant_turn WHERE session_id=? AND request_id=?", String.class, session, payload.get("requestId"))).isEqualTo("FAILED");
            assertThat(generate(payload).path("code").asInt()).isEqualTo(409);
        }
        assertThat(calls).hasValue(5);
        responseMode.set("valid");
        assertThat(generate(payload("recovered")).path("code").asInt()).isZero();
        assertThat(calls).hasValue(6);
        noPublishedWork();
    }

    @Test
    void stoppedTurnCannotBeRevivedByLateProviderResult() throws Exception {
        entered = new CountDownLatch(1); release = new CountDownLatch(1);
        Map<String,Object> payload = payload("stopped");
        CompletableFuture<JsonNode> pending = CompletableFuture.supplyAsync(() -> {
            try { return generate(payload); } catch (Exception ex) { throw new RuntimeException(ex); }
        });
        try {
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            JsonNode stopped = request("POST", endpoint("/turns/" + payload.get("requestId") + "/stop"), ownerAuth, Map.of());
            assertThat(stopped.path("code").asInt()).isZero();
            release.countDown();
            assertThat(pending.get(10, TimeUnit.SECONDS).path("code").asInt()).isEqualTo(409);
            assertThat(jdbc.queryForObject("SELECT status FROM ai_assistant_turn WHERE session_id=?", String.class, session)).isEqualTo("STOPPED");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_assistant_message WHERE session_id=?", Integer.class, session)).isZero();
            assertThat(generate(payload).path("code").asInt()).isEqualTo(409);
            assertThat(calls).hasValue(1);
            noPublishedWork();
        } finally { release.countDown(); pending.get(20, TimeUnit.SECONDS); }
    }

    @Test
    void changedSessionCourseRejectsLateDraftWithoutMessages() throws Exception {
        long otherCourse = jdbc.queryForObject("INSERT INTO course(title,teacher_id,status,created_at) VALUES(?,?,1,now()) RETURNING id", Long.class, unique + "other", teacher);
        jdbc.update("INSERT INTO enroll(user_id,course_id,created_at) VALUES(?,?,now())", owner, otherCourse);
        try {
            assertLateScopeChangeRejected(() -> {
                JsonNode updated = request("PUT", endpoint(""), ownerAuth,
                    Map.of("courseId", otherCourse, "title", "Changed course"));
                assertThat(updated.path("code").asInt()).isZero();
                assertThat(jdbc.queryForObject("SELECT course_id FROM ai_assistant_session WHERE id=?", Long.class, session)).isEqualTo(otherCourse);
            }, 409);
        } finally {
            jdbc.update("UPDATE ai_assistant_session SET course_id=? WHERE id=?", course, session);
            jdbc.update("DELETE FROM enroll WHERE course_id=?", otherCourse);
            jdbc.update("DELETE FROM course WHERE id=?", otherCourse);
        }
    }

    @Test
    void withdrawnEnrollmentRejectsLateDraftWithoutMessages() throws Exception {
        assertLateScopeChangeRejected(() ->
            jdbc.update("DELETE FROM enroll WHERE user_id=? AND course_id=?", owner, course), 403);
    }

    @Test
    void chatTurnCannotBeReusedAsStructuredRequest() throws Exception {
        Map<String,Object> draft = payload("chat-first");
        JsonNode chat = request("POST", "/api/ai/assistant/chat", ownerAuth,
            Map.of("courseId", course, "sessionId", session, "turnId", draft.get("requestId"), "message", "Evidence"));
        assertThat(chat.path("code").asInt()).as(chat.toString()).isZero();
        int modelCalls = calls.get();
        assertThat(generate(draft).path("code").asInt()).isEqualTo(409);
        assertThat(calls).hasValue(modelCalls);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_assistant_turn WHERE session_id=? AND result_payload->>'kind'='QUIZ_DRAFT'", Integer.class, session)).isZero();
    }

    @Test
    void deletedSessionCannotBeRecreatedByLateDraft() throws Exception {
        entered = new CountDownLatch(1); release = new CountDownLatch(1);
        CompletableFuture<JsonNode> pending = CompletableFuture.supplyAsync(() -> {
            try { return generate(payload("deleted")); } catch (Exception ex) { throw new RuntimeException(ex); }
        });
        try {
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(request("DELETE", endpoint(""), ownerAuth, null).path("code").asInt()).isZero();
            release.countDown();
            assertThat(pending.get(10, TimeUnit.SECONDS).path("code").asInt()).isEqualTo(404);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_assistant_turn WHERE session_id=?", Integer.class, session)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_assistant_message WHERE session_id=?", Integer.class, session)).isZero();
            noPublishedWork();
        } finally { release.countDown(); pending.get(20, TimeUnit.SECONDS); }
    }

    private void assertLateScopeChangeRejected(CheckedAction action, int expectedCode) throws Exception {
        entered = new CountDownLatch(1); release = new CountDownLatch(1);
        Map<String,Object> payload = payload("scope-change");
        CompletableFuture<JsonNode> pending = CompletableFuture.supplyAsync(() -> {
            try { return generate(payload); } catch (Exception ex) { throw new RuntimeException(ex); }
        });
        try {
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            action.run();
            release.countDown();
            assertThat(pending.get(10, TimeUnit.SECONDS).path("code").asInt()).isEqualTo(expectedCode);
            assertThat(jdbc.queryForObject("SELECT status FROM ai_assistant_turn WHERE session_id=?", String.class, session)).isEqualTo("FAILED");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_assistant_message WHERE session_id=?", Integer.class, session)).isZero();
            noPublishedWork();
        } finally { release.countDown(); pending.get(20, TimeUnit.SECONDS); }
    }

    @FunctionalInterface
    private interface CheckedAction { void run() throws Exception; }

    private String endpoint(String suffix) { return "/api/ai/assistant/sessions/" + session + suffix; }
    private Map<String,Object> payload(String key) { return new LinkedHashMap<>(Map.of("courseId", course, "sectionId", section, "requestId", unique + key, "topic", "Evidence", "count", 1, "type", "choice", "difficulty", "medium")); }
    private JsonNode generate(Map<String,Object> body) throws Exception { return request("POST", endpoint("/quiz-drafts"), ownerAuth, body); }
    private void noPublishedWork() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM quiz WHERE course_id=?", Integer.class, course)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM wrong_question WHERE user_id=?", Integer.class, owner)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM quiz_question WHERE quiz_id IN (SELECT id FROM quiz WHERE course_id=?)", Integer.class, course)).isZero();
    }

    private long user(String label) {
        return jdbc.queryForObject("INSERT INTO users(username,email,password_hash,role,nickname,created_at) VALUES(?,?, 'noop','STUDENT',?,now()) RETURNING id", Long.class, unique + label, unique + label + "@example.invalid", label);
    }
    private String token(long id) { User user = new User(); user.setId(id); user.setRole("STUDENT"); user.setUsername(unique + id); return tokens.generateTokenPair(user).accessToken(); }
    private JsonNode request(String method, String path, String auth, Object body) throws Exception { return requestWithHeader(method, path, auth, body, null); }
    private JsonNode requestWithHeader(String method, String path, String auth, Object body, String idem) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + auth).header("Content-Type", "application/json");
        if (idem != null) builder.header("Idempotency-Key", idem);
        HttpResponse<String> response = http.send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }
}
