package com.example.learning.modules.podcast;

import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.rag.RagService;
import com.example.learning.modules.rag.model.RagChunk;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Real HTTP/JWT and owned PostgreSQL; model output is a local capturing stub, never a Provider. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "server.address=127.0.0.1", "spring.main.allow-bean-definition-overriding=false",
    "ai.mock-enabled=false", "xfyun.tts.enabled=false", "rag.mock=false", "rag.search.enabled=true", "rag.search.ai-rerank-enabled=false"
})
@ActiveProfiles("test")
class PodcastAuthorizationHttpPostgresIntegrationTest {
    @TempDir static Path storage;
    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry properties) {
        properties.add("storage.local-path", () -> storage.toString());
    }

    @MockBean ChatModel model;
    @MockBean EmbeddingModel embedding;
    @MockBean AdminSettingsService settings;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired ObjectMapper json;
    @Autowired RagService rag;
    @Autowired KnowledgeAssetService assets;
    @Autowired PodcastService podcasts;
    @Autowired PlatformTransactionManager transactions;
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final List<String> prompts = Collections.synchronizedList(new ArrayList<>());
    private long teacher, foreignTeacher, student, outsider, course, foreignCourse, section, foreignSection;

    @BeforeEach
    void fixture() {
        String prefix = "podcast_acl_" + UUID.randomUUID();
        teacher = user(prefix + "_teacher", "TEACHER");
        foreignTeacher = user(prefix + "_foreign_teacher", "TEACHER");
        student = user(prefix + "_student", "STUDENT");
        outsider = user(prefix + "_outsider", "STUDENT");
        course = course(teacher, "LOCAL_COURSE");
        foreignCourse = course(foreignTeacher, "FOREIGN_COURSE_SECRET");
        section = section(course, "LOCAL_SECTION");
        foreignSection = section(foreignCourse, "FOREIGN_SECTION_SECRET");
        jdbc.update("INSERT INTO enroll(user_id, course_id) VALUES (?, ?)", student, course);
        when(settings.isAiEnabled()).thenReturn(true);
        when(embedding.embed(anyList())).thenAnswer(invocation -> {
            List<?> texts = invocation.getArgument(0);
            return texts.stream().map(text -> {
                float[] vector = new float[1536];
                java.util.Arrays.fill(vector, 0.1f);
                return vector;
            }).toList();
        });
        when(model.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            prompts.add(prompt.getContents());
            return new ChatResponse(List.of(new Generation(new AssistantMessage("Synthetic podcast script."))));
        });
        clearInvocations(model);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM innovation_metric_event WHERE user_id IN (?, ?, ?, ?)", teacher, foreignTeacher, student, outsider);
        jdbc.update("DELETE FROM qa_chunk WHERE course_id IN (?, ?) OR owner_id IN (?, ?, ?, ?)", course, foreignCourse, teacher, foreignTeacher, student, outsider);
        jdbc.update("DELETE FROM knowledge_asset WHERE owner_id IN (?, ?, ?, ?)", teacher, foreignTeacher, student, outsider);
        jdbc.update("DELETE FROM podcast WHERE user_id IN (?, ?, ?, ?)", teacher, foreignTeacher, student, outsider);
        jdbc.update("DELETE FROM enroll WHERE course_id IN (?, ?)", course, foreignCourse);
        jdbc.update("DELETE FROM section WHERE course_id IN (?, ?)", course, foreignCourse);
        jdbc.update("DELETE FROM course WHERE id IN (?, ?)", course, foreignCourse);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)", teacher, foreignTeacher, student, outsider);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id IN (?, ?, ?, ?)", Long.class,
            teacher, foreignTeacher, student, outsider)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM course WHERE id IN (?, ?)", Long.class, course, foreignCourse)).isZero();
    }

    @Test
    void outsidersCannotGenerateOrDraftEvenWhenProviderFails() throws Exception {
        when(model.call(any(Prompt.class))).thenThrow(new IllegalStateException("synthetic model unavailable"));
        for (long actor : List.of(outsider, foreignTeacher)) {
            for (String operation : List.of("draft", "generate")) {
                for (int repeat = 0; repeat < 2; repeat++) {
                    denied(actor, operation, course, section);
                }
            }
        }
        verifyNoInteractions(model);
        noArtifacts();
    }

    @Test
    void sectionsMustBelongToAnAuthorizedExplicitCourse() throws Exception {
        for (String operation : List.of("draft", "generate")) {
            denied(student, operation, course, foreignSection);
            denied(student, operation, null, foreignSection);
            denied(student, operation, foreignCourse, foreignSection);
            denied(teacher, operation, course, Long.MAX_VALUE);
        }
        verifyNoInteractions(model);
        noArtifacts();
    }

    @Test
    void promptAndEvidenceOnlyContainCourseSharedAndActorsPrivateChunks() throws Exception {
        chunk(teacher, "course", "topic SHARED_ALLOWED");
        chunk(student, "private", "topic STUDENT_PRIVATE_ALLOWED");
        chunk(outsider, "private", "topic OTHER_PRIVATE_SECRET");
        chunk(teacher, "class", "topic CLASS_ONLY_SECRET");
        JsonNode result = success(request(student, "draft", course, section));
        assertThat(prompts).hasSize(1);
        assertThat(prompts.get(0)).contains("SHARED_ALLOWED", "STUDENT_PRIVATE_ALLOWED")
            .doesNotContain("OTHER_PRIVATE_SECRET", "CLASS_ONLY_SECRET", "FOREIGN_");
        assertThat(result.path("data").path("evidence").toString())
            .doesNotContain("OTHER_PRIVATE_SECRET", "CLASS_ONLY_SECRET");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM podcast WHERE user_id = ?", Long.class, student)).isZero();
    }

    @Test
    void generatedPersonalScriptsStayPrivateAndForeignReadersAreDenied() throws Exception {
        chunk(student, "private", "topic STUDENT_PRIVATE_ALLOWED");
        JsonNode result = success(request(student, "generate", course, section));
        long id = result.path("data").path("id").asLong();
        assertThat(id).isPositive();
        assertThat(result.path("data").path("status").asText()).isEqualTo("script_only");
        assertThat(jdbc.queryForObject("SELECT user_id FROM podcast WHERE id = ?", Long.class, id)).isEqualTo(student);
        assertThat(jdbc.queryForList("SELECT visibility FROM knowledge_asset WHERE podcast_id = ?", String.class, id))
            .containsExactly("private");
        assertThat(jdbc.queryForList("SELECT visibility FROM qa_chunk WHERE meta->>'podcastId' = ?", String.class, Long.toString(id)))
            .isNotEmpty().containsOnly("private");
        HttpResponse<String> denied = get(outsider, "/api/podcast/" + id);
        assertThat(denied.statusCode()).isEqualTo(200);
        assertThat(json.readTree(denied.body()).path("code").asInt()).isEqualTo(404);
    }

    @Test
    void deletionIsOwnerOnlyAndRemovesThePersonalScriptIndexAtomically() throws Exception {
        long id = success(request(student, "generate", course, section)).path("data").path("id").asLong();
        long assetId = jdbc.queryForObject("SELECT id FROM knowledge_asset WHERE podcast_id = ?", Long.class, id);
        HttpResponse<String> foreign = client.send(builder(teacher, "/api/podcast/" + id).DELETE().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(foreign.statusCode()).isEqualTo(200);
        assertThat(json.readTree(foreign.body()).path("code").asInt()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM podcast WHERE id=?", Long.class, id)).isEqualTo(1);
        success(client.send(builder(student, "/api/podcast/" + id).DELETE().build(), HttpResponse.BodyHandlers.ofString()));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM podcast WHERE id=?", Long.class, id)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_asset WHERE podcast_id=?", Long.class, id)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM qa_chunk WHERE source=?", Long.class, "asset:" + assetId)).isZero();
        HttpResponse<String> repeated = client.send(builder(student, "/api/podcast/" + id).DELETE().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(repeated.statusCode()).isEqualTo(200);
        assertThat(json.readTree(repeated.body()).path("code").asInt()).isEqualTo(404);
    }

    @Test
    void delayedScriptIngestionCannotRecreateAssetsAfterPodcastDeletion() throws Exception {
        long id = success(request(student, "generate", course, section)).path("data").path("id").asLong();
        success(client.send(builder(student, "/api/podcast/" + id).DELETE().build(), HttpResponse.BodyHandlers.ofString()));
        clearInvocations(embedding);
        assertThat(assets.ingestPodcastScript(id, student, course, section, "topic", "private late script")).isNull();
        verifyNoInteractions(embedding);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_asset WHERE podcast_id=?", Long.class, id)).isZero();
    }

    @Test
    void deletionWaitsForInFlightIndexingThenRemovesItsAssets() throws Exception {
        long id = success(request(student, "generate", course, section)).path("data").path("id").asLong();
        CountDownLatch indexing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Integer> deletingPid = new CompletableFuture<>();
        var pool = Executors.newFixedThreadPool(2);
        try {
            when(embedding.embed(anyList())).thenAnswer(invocation -> {
                indexing.countDown();
                assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                List<?> texts = invocation.getArgument(0);
                return texts.stream().map(text -> new float[1536]).toList();
            });
            var index = pool.submit(() -> assets.ingestPodcastScript(id, student, course, section, "topic", "private concurrent script"));
            assertThat(indexing.await(5, TimeUnit.SECONDS)).isTrue();
            var deletion = pool.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                deletingPid.complete(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                podcasts.deletePodcast(id, student);
            }));
            int pid = deletingPid.get(5, TimeUnit.SECONDS);
            boolean blocked = false;
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < until) {
                if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT cardinality(pg_blocking_pids(?)) > 0", Boolean.class, pid))) {
                    blocked = true;
                    break;
                }
                Thread.sleep(20);
            }
            assertThat(blocked).as("real PostgreSQL row lock orders indexing before deletion").isTrue();
            release.countDown();
            assertThat(index.get(5, TimeUnit.SECONDS)).isNotNull();
            deletion.get(5, TimeUnit.SECONDS);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM podcast WHERE id=?", Long.class, id)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_asset WHERE podcast_id=?", Long.class, id)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM qa_chunk WHERE meta->>'podcastId'=?", Long.class, Long.toString(id))).isZero();
        } finally {
            release.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void revokedEnrollmentCannotFetchFreshEvidenceFromAnOwnedSavedPodcast() throws Exception {
        long id = success(request(student, "generate", course, section)).path("data").path("id").asLong();
        jdbc.update("DELETE FROM enroll WHERE user_id = ? AND course_id = ?", student, course);
        JsonNode detail = success(get(student, "/api/podcast/" + id)).path("data");
        assertThat(detail.path("script").asText()).isNotBlank();
        assertThat(detail.path("evidence").isEmpty()).isTrue();
        denied(student, "draft", course, section);
    }

    @Test
    void courseTeacherCannotPreviewOrExtractAnotherUsersPersonalPodcastAsset() throws Exception {
        long id = success(request(student, "generate", course, section)).path("data").path("id").asLong();
        long asset = jdbc.queryForObject("SELECT id FROM knowledge_asset WHERE podcast_id = ?", Long.class, id);
        clearInvocations(model);
        JsonNode listed = success(get(teacher, "/api/knowledge-assets?courseId=" + course)).path("data");
        assertThat(listed.toString()).doesNotContain("Synthetic podcast script.");
        assertThat(listed.findValues("id")).noneMatch(value -> value.asLong() == asset);
        HttpResponse<String> response = client.send(builder(teacher, "/api/knowledge-graph/extract/asset")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("assetId", asset, "courseId", course)))).build(),
            HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(json.readTree(response.body()).path("code").asInt()).isEqualTo(403);
        verifyNoInteractions(model);
    }

    @Test
    void legacyCourseVisiblePodcastChunksRemainPersonalInPromptAndEvidence() throws Exception {
        long id = success(request(student, "generate", course, section)).path("data").path("id").asLong();
        jdbc.update("UPDATE knowledge_asset SET visibility='course', text_content='topic LEGACY_PODCAST_SECRET' WHERE podcast_id = ?", id);
        jdbc.update("UPDATE qa_chunk SET visibility='course', content='topic LEGACY_PODCAST_SECRET', meta='{}'::jsonb WHERE meta->>'podcastId' = ?", Long.toString(id));
        // Legacy rows can lack metadata: asset:<id> still identifies their origin.
        prompts.clear();
        JsonNode result = success(request(teacher, "draft", course, section));
        assertThat(prompts).hasSize(1);
        assertThat(prompts.get(0)).doesNotContain("LEGACY_PODCAST_SECRET");
        assertThat(result.path("data").path("evidence").toString()).doesNotContain("LEGACY_PODCAST_SECRET");
        prompts.clear();
        success(request(student, "draft", course, section));
        assertThat(prompts.get(0)).contains("LEGACY_PODCAST_SECRET");
    }

    @Test
    void legacyPodcastFilterAppliesToVectorAndKeywordSearchWithoutHidingOrdinaryCourseMaterial() throws Exception {
        long id = success(request(student, "generate", course, section)).path("data").path("id").asLong();
        jdbc.update("UPDATE qa_chunk SET visibility='course', content='topic LEGACY_PODCAST_SECRET' WHERE meta->>'podcastId' = ?", Long.toString(id));
        chunk(teacher, "course", "topic SHARED_ALLOWED");
        for (boolean fallback : List.of(false, true)) {
            if (fallback) {
                when(embedding.embed(anyList())).thenThrow(new IllegalStateException("synthetic embedding unavailable"));
            }
            for (List<RagChunk> results : List.of(
                rag.searchCourseVisibleForStudent("topic", course, teacher, 20),
                rag.searchCourseVisibleEnhancedForStudent("topic", course, teacher, 20, 1.5, true),
                rag.searchWithoutPrivate("topic", course, null, 20),
                rag.searchEnhancedWithoutPrivate("topic", course, null, 20, 1.5, true))) {
                assertThat(results).extracting(RagChunk::content).contains("topic SHARED_ALLOWED")
                    .doesNotContain("topic LEGACY_PODCAST_SECRET");
            }
            assertThat(rag.searchCourseVisibleForStudent("topic", course, student, 20))
                .extracting(RagChunk::content).contains("topic LEGACY_PODCAST_SECRET", "topic SHARED_ALLOWED");
        }
    }

    @Test
    void ownerAndEnrolledStudentCanDraftAndStandaloneContentRemainsSupported() throws Exception {
        for (long actor : List.of(teacher, student)) {
            JsonNode result = success(request(actor, "draft", course, section));
            assertThat(result.path("data").path("script").asText()).isNotBlank();
        }
        prompts.clear();
        success(request(outsider, "draft", null, null));
        assertThat(prompts).hasSize(1);
        assertThat(prompts.get(0)).doesNotContain("LOCAL_COURSE", "FOREIGN_", "LOCAL_SECTION");
    }

    private void denied(long actor, String operation, Long courseId, Long sectionId) throws Exception {
        HttpResponse<String> response = request(actor, operation, courseId, sectionId);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).as(operation + " must refuse scope before side effects").isEqualTo(404);
        assertThat(body.toString()).doesNotContain("FOREIGN_", "LOCAL_COURSE", "LOCAL_SECTION");
    }

    private void noArtifacts() {
        for (String table : List.of("podcast", "knowledge_asset", "innovation_metric_event")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE course_id IN (?, ?)",
                Long.class, course, foreignCourse)).as(table).isZero();
        }
    }

    private JsonNode success(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json.readTree(response.body());
        assertThat(body.path("code").asInt()).isZero();
        return body;
    }

    private HttpResponse<String> request(long actor, String operation, Long courseId, Long sectionId) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("courseId", courseId); body.put("sectionId", sectionId);
        body.put("title", "topic"); body.put("content", "topic synthetic material");
        return client.send(builder(actor, "/api/podcast/" + operation)
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(long actor, String path) throws Exception {
        return client.send(builder(actor, path).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder builder(long actor, String path) {
        User user = new User(); user.setId(actor);
        user.setRole(actor == teacher || actor == foreignTeacher ? "TEACHER" : "STUDENT");
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(20))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + tokens.generateTokenPair(user).accessToken());
    }

    private long user(String name, String role) {
        return jdbc.queryForObject("INSERT INTO users(username, role) VALUES (?, ?) RETURNING id", Long.class, name, role);
    }
    private long course(long owner, String title) {
        return jdbc.queryForObject("INSERT INTO course(title, description, teacher_id, status) VALUES (?, ?, ?, 1) RETURNING id",
            Long.class, title, title + " description", owner);
    }
    private long section(long courseId, String title) {
        return jdbc.queryForObject("INSERT INTO section(course_id, title, sort) VALUES (?, ?, 1) RETURNING id", Long.class, courseId, title);
    }
    private void chunk(long owner, String visibility, String content) {
        String vector = "[" + String.join(",", Collections.nCopies(1536, "0.1")) + "]";
        jdbc.update("INSERT INTO qa_chunk(source, owner_id, course_id, visibility, content, embedding) VALUES (?, ?, ?, ?, ?, ?::vector)",
            "podcast-acl:" + UUID.randomUUID(), owner, course, visibility, content, vector);
    }
}
