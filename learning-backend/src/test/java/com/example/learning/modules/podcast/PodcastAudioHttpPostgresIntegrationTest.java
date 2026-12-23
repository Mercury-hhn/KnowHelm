package com.example.learning.modules.podcast;

import cn.xfyun.api.TtsClient;
import cn.xfyun.service.tts.AbstractTtsWebSocketListener;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Actual HTTP/JWT -> generation -> PG/file publication -> protected media -> deletion.
 * Models, platform settings and the external TTS client are stubs; bytes prove transport, not decoding.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "server.address=127.0.0.1", "spring.main.allow-bean-definition-overriding=false",
    "xfyun.tts.enabled=true", "xfyun.tts.app-id=synthetic-no-network", "xfyun.tts.timeout-seconds=1",
    "xfyun.tts.host=127.0.0.1:9",
    "rag.mock=false", "rag.search.enabled=true", "rag.search.ai-rerank-enabled=false"
})
@ActiveProfiles("test")
class PodcastAudioHttpPostgresIntegrationTest {
    @TempDir static Path storage;
    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry properties) {
        properties.add("storage.local-path", () -> storage.toString());
    }

    @MockBean ChatModel model;
    @MockBean EmbeddingModel embedding;
    @MockBean AdminSettingsService settings;
    @SpyBean(proxyTargetAware = true) PodcastService podcasts;
    @Autowired PodcastAudioCompletionService completion;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired ObjectMapper json;
    @LocalServerPort int port;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private TtsClient tts;
    private long teacher, owner, peer, course, section;

    @BeforeEach
    void fixture() {
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo("learning_core_20261030");
        assertThat(jdbc.queryForObject("SELECT inet_server_port()", Integer.class)).isEqualTo(55438);
        assertThat(jdbc.queryForObject("SHOW data_directory", String.class))
            .isEqualTo("/home/mhr5933/xuexitong-core-20261030/pg");
        assertThat(AopUtils.isAopProxy(podcasts)).isTrue();
        assertThat(AopUtils.isAopProxy(completion)).isTrue();
        String prefix = "podcast_audio_http_" + UUID.randomUUID();
        teacher = user(prefix + "_teacher", "TEACHER");
        owner = user(prefix + "_owner", "STUDENT");
        peer = user(prefix + "_peer", "STUDENT");
        course = jdbc.queryForObject("""
            INSERT INTO course(title, teacher_id, status) VALUES ('synthetic audio course', ?, 1) RETURNING id
            """, Long.class, teacher);
        section = jdbc.queryForObject("""
            INSERT INTO section(course_id, title, sort) VALUES (?, 'synthetic section', 1) RETURNING id
            """, Long.class, course);
        jdbc.update("INSERT INTO enroll(user_id, course_id) VALUES (?, ?), (?, ?)", owner, course, peer, course);
        when(settings.isAiEnabled()).thenReturn(true);
        when(model.call(any(Prompt.class))).thenReturn(
            new ChatResponse(List.of(new Generation(new AssistantMessage("Synthetic saved script.")))));
        when(embedding.embed(anyList())).thenAnswer(call -> {
            List<?> texts = call.getArgument(0);
            return texts.stream().map(text -> {
                float[] vector = new float[1536];
                Arrays.fill(vector, 0.1f);
                return vector;
            }).toList();
        });
        tts = mock(TtsClient.class);
        doReturn(tts).when(podcasts).buildTtsClient();
    }

    @AfterEach
    void cleanup() throws Exception {
        for (Long id : jdbc.queryForList("SELECT id FROM podcast WHERE user_id IN (?, ?, ?)",
            Long.class, teacher, owner, peer)) {
            Long actor = jdbc.queryForObject("SELECT user_id FROM podcast WHERE id=?", Long.class, id);
            podcasts.deletePodcast(id, actor);
        }
        awaitIdle();
        jdbc.update("DELETE FROM innovation_metric_event WHERE user_id IN (?, ?, ?)", teacher, owner, peer);
        jdbc.update("DELETE FROM qa_chunk WHERE course_id=? OR owner_id IN (?, ?, ?)", course, teacher, owner, peer);
        jdbc.update("DELETE FROM knowledge_asset WHERE owner_id IN (?, ?, ?)", teacher, owner, peer);
        jdbc.update("DELETE FROM enroll WHERE course_id=?", course);
        jdbc.update("DELETE FROM section WHERE course_id=?", course);
        jdbc.update("DELETE FROM course WHERE id=?", course);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", teacher, owner, peer);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id IN (?, ?, ?)",
            Long.class, teacher, owner, peer)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM course WHERE id=?", Long.class, course)).isZero();
        assertThat(fileCount()).isZero();
    }

    @Test
    void generatedAudioIsPrivateSupportsRangeAndBecomesInaccessibleAfterHttpDeletion() throws Exception {
        byte[] audio = new byte[2048];
        for (int i = 0; i < audio.length; i++) audio[i] = (byte) (i % 251);
        doAnswer(call -> { call.<AbstractTtsWebSocketListener>getArgument(1).onSuccess(audio); return null; })
            .when(tts).send(anyString(), any());

        long id = generate();
        JsonNode detail = awaitStatus(id, "completed");
        assertThat(detail.path("duration_seconds").isNull()).isTrue();
        assertThat(detail.path("script").asText()).isEqualTo("Synthetic saved script.");
        String audioUrl = detail.path("audio_url").asText();
        assertThat(audioUrl).startsWith("/files/");
        JsonNode listing = success(send(owner, "/api/podcast/list", "GET", null)).path("data");
        assertThat(listing).hasSize(1);
        assertThat(listing.get(0).path("audioUrl").asText()).isEqualTo(audioUrl);
        assertThat(listing.get(0).path("durationSeconds").isNull()).isTrue();

        HttpResponse<byte[]> whole = media(owner, audioUrl, "GET", null);
        assertThat(whole.statusCode()).isEqualTo(200);
        assertThat(whole.body()).isEqualTo(audio);
        assertThat(whole.headers().firstValue("Content-Type")).contains("audio/mpeg");
        assertThat(whole.headers().firstValue("Cache-Control").orElseThrow()).contains("private", "no-store");
        assertThat(whole.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
        HttpResponse<byte[]> head = media(owner, audioUrl, "HEAD", null);
        assertThat(head.statusCode()).isEqualTo(200);
        assertThat(head.body()).isEmpty();
        assertThat(head.headers().firstValueAsLong("Content-Length").orElseThrow()).isEqualTo(audio.length);
        HttpResponse<byte[]> range = media(owner, audioUrl, "GET", "bytes=16-47");
        assertThat(range.statusCode()).isEqualTo(206);
        assertThat(range.headers().firstValue("Content-Range")).contains("bytes 16-47/2048");
        assertThat(range.body()).isEqualTo(Arrays.copyOfRange(audio, 16, 48));
        assertThat(media(null, audioUrl, "GET", null).statusCode()).isEqualTo(403);
        for (long other : List.of(peer, teacher)) {
            deniedMedia(media(other, audioUrl, "GET", null));
            assertThat(success(send(other, "/api/podcast/list", "GET", null)).path("data")).isEmpty();
            business(send(other, "/api/podcast/" + id, "GET", null), 404);
        }
        verify(tts, times(1)).send(anyString(), any());
        assertThat(fileCount()).isEqualTo(1);

        success(send(owner, "/api/podcast/" + id, "DELETE", null));
        awaitIdle();
        deniedMedia(media(owner, audioUrl, "GET", null));
        business(send(owner, "/api/podcast/" + id, "DELETE", null), 404);
        assertGone(id);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM document_file_cleanup WHERE file_path=?",
            Long.class, audioUrl.substring("/files/".length()))).isZero();
    }

    @Test
    void providerCallbackFailureKeepsTheScriptWithoutInventingPlayableAudio() throws Exception {
        doAnswer(call -> {
            call.<AbstractTtsWebSocketListener>getArgument(1).onFail(null, new Exception("synthetic SDK failure"), null);
            return null;
        }).when(tts).send(anyString(), any());
        long id = generate();
        JsonNode detail = awaitStatus(id, "failed");
        assertThat(detail.path("script").asText()).isEqualTo("Synthetic saved script.");
        assertThat(detail.path("audio_url").isNull()).isTrue();
        assertThat(detail.path("duration_seconds").isNull()).isTrue();
        assertThat(fileCount()).isZero();
        verify(tts).closeWebsocket();
        success(send(owner, "/api/podcast/" + id, "DELETE", null));
        assertGone(id);
    }

    @Test
    void onlyOwnerDeletionCancelsSynthesisAndLateCallbackCannotRestoreAudio() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        AtomicReference<AbstractTtsWebSocketListener> callback = new AtomicReference<>();
        doAnswer(call -> { callback.set(call.getArgument(1)); entered.countDown(); return null; })
            .when(tts).send(anyString(), any());
        long id = generate();
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        business(send(peer, "/api/podcast/" + id, "DELETE", null), 404);
        business(send(teacher, "/api/podcast/" + id, "DELETE", null), 404);
        verify(tts, never()).closeWebsocket();
        success(send(owner, "/api/podcast/" + id, "DELETE", null));
        awaitIdle();
        verify(tts, atLeastOnce()).closeWebsocket();
        callback.get().onSuccess(new byte[2048]);
        assertGone(id);
        business(send(owner, "/api/podcast/" + id, "GET", null), 404);
    }

    private long generate() throws Exception {
        JsonNode result = success(send(owner, "/api/podcast/generate", "POST", Map.of(
            "courseId", course, "sectionId", section, "title", "synthetic audio", "content", "synthetic input")));
        assertThat(result.path("data").path("status").asText()).isEqualTo("processing");
        long id = result.path("data").path("id").asLong();
        assertThat(id).isPositive();
        return id;
    }

    private JsonNode awaitStatus(long id, String status) throws Exception {
        JsonNode detail = null;
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            detail = success(send(owner, "/api/podcast/" + id, "GET", null)).path("data");
            if (status.equals(detail.path("status").asText())) break;
            Thread.sleep(20);
        } while (System.nanoTime() < until);
        assertThat(detail.path("status").asText()).isEqualTo(status);
        awaitIdle();
        return detail;
    }

    private void awaitIdle() throws Exception {
        ThreadPoolExecutor executor = (ThreadPoolExecutor) ReflectionTestUtils.getField(podcasts, "executorService");
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < until && (executor.getActiveCount() != 0 || !executor.getQueue().isEmpty())) {
            Thread.sleep(20);
        }
        assertThat(executor.getActiveCount()).isZero();
        assertThat(executor.getQueue()).isEmpty();
    }

    private void assertGone(long id) throws Exception {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM podcast WHERE id=?", Long.class, id)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_asset WHERE podcast_id=?", Long.class, id)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM qa_chunk WHERE meta->>'podcastId'=?",
            Long.class, Long.toString(id))).isZero();
        assertThat(fileCount()).isZero();
    }

    private long fileCount() throws Exception {
        try (var paths = Files.walk(storage)) {
            return paths.filter(Files::isRegularFile).count();
        }
    }

    private void deniedMedia(HttpResponse<byte[]> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json.readTree(response.body()).path("code").asInt()).isEqualTo(403);
    }

    private JsonNode success(HttpResponse<String> response) throws Exception { return business(response, 0); }
    private JsonNode business(HttpResponse<String> response, int code) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).isEqualTo(code);
        return body;
    }

    private HttpResponse<String> send(Long actor, String path, String method, Map<String, Object> body) throws Exception {
        var content = body == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body));
        return http.send(builder(actor, path).header("Content-Type", "application/json").method(method, content).build(),
            HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<byte[]> media(Long actor, String path, String method, String range) throws Exception {
        var request = builder(actor, path).method(method, HttpRequest.BodyPublishers.noBody());
        if (range != null) request.header("Range", range);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpRequest.Builder builder(Long actor, String path) {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(20));
        if (actor != null) {
            User user = new User(); user.setId(actor); user.setRole(actor == teacher ? "TEACHER" : "STUDENT");
            request.header("Authorization", "Bearer " + tokens.generateTokenPair(user).accessToken());
        }
        return request;
    }

    private long user(String name, String role) {
        return jdbc.queryForObject("INSERT INTO users(username, role) VALUES (?, ?) RETURNING id", Long.class, name, role);
    }
}
