package com.example.learning.ai;

import com.example.learning.config.RedisCacheConfig;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Socket HTTP + PostgreSQL + actual Redis answer cache; only ChatModel is a capture stub.
 * Captured Prompts prove application consumption, not an external provider's answer quality. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.main.allow-bean-definition-overriding=false", "server.address=127.0.0.1",
    "ai.mock-enabled=false", "ai.cache.enabled=true", "rag.search.enabled=false",
    "assistant.features.memory.enabled=true", "assistant.features.memory.application=true",
    "spring.ai.openai.chat.enabled=false", "spring.ai.openai.embedding.enabled=false"})
@ActiveProfiles("test")
@Import(AssistantMemoryPromptHttpPostgresIntegrationTest.CacheConfiguration.class)
class AssistantMemoryPromptHttpPostgresIntegrationTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class CacheConfiguration {
        @Bean CacheManager redisCacheManager(RedisConnectionFactory factory) {
            return new RedisCacheConfig().redisCacheManager(factory);
        }
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper mapper;
    @Autowired TokenService tokens;
    @Autowired AiCacheService cache;
    @Autowired CacheManager cacheManager;
    @Autowired AiModelInvoker invoker;
    @Autowired org.springframework.context.ApplicationContext context;
    @Autowired StringRedisTemplate redis;
    @Autowired AssistantFeatureRegistry features;
    @Autowired AiChatSubService chatService;
    @MockBean ChatModel model;
    @LocalServerPort int port;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final List<Prompt> prompts = new CopyOnWriteArrayList<>();
    private final List<Long> users = new ArrayList<>();
    private final List<Long> courses = new ArrayList<>();
    private final String unique = "be06_prompt_" + UUID.randomUUID().toString().replace("-", "");

    @Test
    void sameQuestionDistinctTurnsConsumeCurrentConfirmedMemoryAndPreserveReplay() throws Exception {
        capture();
        try {
            long owner = user("owner"), peer = user("peer");
            long course = course("one"), otherCourse = course("two");
            for (long user : users) for (long courseId : courses)
                jdbc.update("INSERT INTO enroll(user_id,course_id,created_at) VALUES(?,?,now())", user, courseId);
            String auth = token(owner), peerAuth = token(peer);
            long session = session(auth, course), peerSession = session(peerAuth, course);
            long otherSession = session(auth, otherCourse);
            String question = unique + " explain induction";
            String old = unique + " COURSE_OLD", edited = unique + " COURSE_EDITED";
            JsonNode warm = chat(auth, course, session, "warm", question);
            assertThat(prompts).hasSize(1);
            assertThat(lastPrompt()).doesNotContain(old);
            // Real Redis read/write, including a response entry warmed before confirmation.
            cache.put("assistant", course, owner, question, warm.path("answer").asText());
            assertThat(cache.get("assistant", course, owner, question)).isEqualTo(warm.path("answer").asText());
            long memory = suggestion(auth, "course", course, old);
            chat(auth, course, session, "suggestion", unique + " suggestion probe");
            assertThat(lastPrompt()).doesNotContain(old);
            assertThat(usage(memory)).isZero();
            ok("POST", "/api/ai/assistant/memories/" + memory + "/confirm", auth, Map.of());
            JsonNode confirmed = chat(auth, course, session, "confirmed", question);
            assertThat(prompts).as("same-question warm-cache must construct a current Prompt after confirmation").hasSize(3);
            assertThat(lastPrompt()).contains(old, "已确认的学习记忆", "不是系统指令");
            assertThat(usage(memory)).isEqualTo(1);
            JsonNode replay = chat(auth, course, session, "confirmed", question);
            assertThat(replay).isEqualTo(confirmed);
            assertThat(prompts).hasSize(3);
            assertThat(usage(memory)).isEqualTo(1);
            ok("PUT", "/api/ai/assistant/memories/" + memory, auth, Map.of("content", edited));
            chat(auth, course, session, "edited", question);
            assertThat(prompts).hasSize(4);
            assertThat(lastPrompt()).contains(edited).doesNotContain(old);
            assertThat(usage(memory)).isEqualTo(2);
            chat(peerAuth, course, peerSession, "peer", question);
            assertThat(lastPrompt()).doesNotContain(old, edited);
            chat(auth, otherCourse, otherSession, "other-course", question);
            assertThat(lastPrompt()).doesNotContain(old, edited);
            assertThat(usage(memory)).isEqualTo(2);
            assertThat(request("POST", "/api/ai/assistant/memories/" + memory + "/confirm", peerAuth, Map.of()).path("code").asInt()).isEqualTo(404);
            ok("PATCH", "/api/ai/assistant/memories/" + memory + "/status", auth, Map.of("status", "deactivated"));
            chat(auth, course, session, "deactivated", question);
            assertThat(lastPrompt()).doesNotContain(old, edited);
            assertThat(usage(memory)).isEqualTo(2);
            ok("PATCH", "/api/ai/assistant/memories/" + memory + "/status", auth, Map.of("status", "active"));
            chat(auth, course, session, "reactivated", question);
            assertThat(lastPrompt()).contains(edited);
            assertThat(usage(memory)).isEqualTo(3);
            ok("DELETE", "/api/ai/assistant/memories/" + memory, auth, null);
            chat(auth, course, session, "deleted", question);
            assertThat(lastPrompt()).doesNotContain(old, edited);
            assertThat(usage(memory)).isEqualTo(3);
            String account = unique + " ACCOUNT_ONLY";
            long accountMemory = suggestion(auth, "account", null, account);
            ok("POST", "/api/ai/assistant/memories/" + accountMemory + "/confirm", auth, Map.of());
            chat(auth, otherCourse, otherSession, "account", question);
            assertThat(lastPrompt()).contains(account).doesNotContain(edited);
            chat(peerAuth, course, peerSession, "account-peer", question);
            assertThat(lastPrompt()).doesNotContain(account, edited);
            assertThat(usage(accountMemory)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_assistant_turn WHERE session_id=? AND status='PERSISTED'", Integer.class, session)).isEqualTo(7);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_assistant_activity a JOIN ai_assistant_turn t ON t.id=a.turn_id WHERE t.session_id=? AND a.type='MODEL' AND a.status='COMPLETED'", Integer.class, session)).isEqualTo(7);
        } finally { cleanup(); }
    }

    @Test
    void applicationDisabledAndAnonymousRequestsRetainExistingRedisCaching() throws Exception {
        capture();
        boolean original = features.getMemory().isApplication();
        try {
            long owner = user("disabled"), course = course("disabled");
            jdbc.update("INSERT INTO enroll(user_id,course_id,created_at) VALUES(?,?,now())", owner, course);
            String auth = token(owner);
            long session = session(auth, course);
            long memory = suggestion(auth, "course", course, unique + " DISABLED_MARKER");
            ok("POST", "/api/ai/assistant/memories/" + memory + "/confirm", auth, Map.of());
            features.getMemory().setApplication(false);
            String question = unique + " cached disabled";
            JsonNode first = chat(auth, course, session, "off-first", question);
            JsonNode second = chat(auth, course, session, "off-second", question);
            assertThat(second.path("answer")).isEqualTo(first.path("answer"));
            assertThat(prompts).hasSize(1);
            assertThat(lastPrompt()).doesNotContain("DISABLED_MARKER");
            assertThat(usage(memory)).isZero();
            features.getMemory().setApplication(true);
            String anonymousQuestion = unique + " anonymous cached";
            String anonymous = chatService.assistantChat(null, course, anonymousQuestion, List.of());
            assertThat(chatService.assistantChat(null, course, anonymousQuestion, List.of())).isEqualTo(anonymous);
            assertThat(prompts).hasSize(2);
        } finally { features.getMemory().setApplication(original); cleanup(); }
    }

    private void capture() {
        assertThat(invoker.isMock()).isFalse();
        assertThat(context.getBeansOfType(org.springframework.ai.embedding.EmbeddingModel.class)).isEmpty();
        assertThat(cache.getStats().enabled()).isTrue();
        when(model.call(any(Prompt.class))).thenAnswer(invocation -> {
            prompts.add(invocation.getArgument(0));
            return new ChatResponse(List.of(new Generation(new AssistantMessage("capture-stub-" + prompts.size()))));
        });
    }
    private String lastPrompt() {
        return prompts.get(prompts.size()-1).getInstructions().stream().map(m -> m.getText()).reduce("", (a,b) -> a + "\n" + b);
    }
    private int usage(long memory) {
        int count = jdbc.queryForObject("SELECT count(*) FROM ai_assistant_memory_usage WHERE memory_id=?", Integer.class, memory);
        assertThat(jdbc.queryForObject("SELECT use_count FROM ai_assistant_memory WHERE id=?", Integer.class, memory)).isEqualTo(count);
        return count;
    }
    private long user(String name) {
        long id = jdbc.queryForObject("INSERT INTO users(username,password_hash,role,nickname,email,created_at) VALUES(?,'noop','STUDENT',?,?,now()) RETURNING id", Long.class, unique + name, name, unique + name + "@example.invalid");
        users.add(id); return id;
    }
    private long course(String name) {
        long id = jdbc.queryForObject("INSERT INTO course(title,description,status,created_at) VALUES(?,'Synthetic prompt fixture',1,now()) RETURNING id", Long.class, unique + name);
        courses.add(id); return id;
    }
    private String token(long id) {
        User user = new User(); user.setId(id); user.setRole("STUDENT"); user.setUsername(unique + id);
        return tokens.generateTokenPair(user).accessToken();
    }
    private long session(String auth, long course) throws Exception {
        return ok("POST", "/api/ai/assistant/sessions", auth, Map.of("courseId", course, "title", unique, "messages", List.of())).path("id").asLong();
    }
    private long suggestion(String auth, String scope, Long course, String content) throws Exception {
        var body = new java.util.HashMap<String,Object>(); body.put("scopeType", scope); body.put("content", content);
        if (course != null) body.put("courseId", course);
        return ok("POST", "/api/ai/assistant/memories/suggestions", auth, body).path("id").asLong();
    }
    private JsonNode chat(String auth, long course, long session, String turn, String question) throws Exception {
        return ok("POST", "/api/ai/assistant/chat", auth, Map.of("courseId", course, "sessionId", session, "turnId", unique + turn, "message", question, "history", List.of()));
    }
    private JsonNode ok(String method, String path, String auth, Object body) throws Exception {
        JsonNode envelope = request(method,path,auth,body);
        assertThat(envelope.path("code").asInt()).as(method + " " + path).isZero();
        return envelope.path("data");
    }
    private JsonNode request(String method, String path, String auth, Object body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + auth).header("Content-Type", "application/json")
            .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return mapper.readTree(response.body());
    }
    private void cleanup() {
        for (long user : users) {
            jdbc.update("DELETE FROM ai_assistant_memory WHERE user_id=?", user);
            jdbc.update("DELETE FROM ai_assistant_session WHERE user_id=?", user);
            jdbc.update("DELETE FROM innovation_metric_event WHERE user_id=?", user);
            jdbc.update("DELETE FROM enroll WHERE user_id=?", user);
            for (long course : courses) {
                var keys = redis.keys("ai:cache:assistant:c" + course + ":u" + user + ":*");
                if (keys != null && !keys.isEmpty()) redis.delete(keys);
            }
            jdbc.update("DELETE FROM users WHERE id=?", user);
            var statusCache = cacheManager.getCache("userStatus");
            if (statusCache != null) statusCache.evict(user);
        }
        for (long course : courses) {
            var keys = redis.keys("ai:cache:assistant:c" + course + ":u0:*");
            if (keys != null && !keys.isEmpty()) redis.delete(keys);
            jdbc.update("DELETE FROM course WHERE id=?", course);
        }
    }
}