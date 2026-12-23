package com.example.learning.modules.teachingwrite;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.example.learning.storage.FileStorageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real PostgreSQL and random-port HTTP; only the indexing provider is a stub. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"server.address=127.0.0.1", "spring.main.allow-bean-definition-overriding=false"})
@ActiveProfiles("test")
class TeachingWritePostgresIntegrationTest {
    private static final Path STORAGE = newStorage();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("storage.local-path", () -> STORAGE.toString());
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired TeachingWriteService service;
    @Autowired CourseService courses;
    @Autowired TokenService tokens;
    @Autowired com.example.learning.storage.DocumentFileCleanupService cleanupFiles;
    @SpyBean TeachingWriteReceiptRepository receipts;
    @SpyBean FileStorageService storage;
    @MockBean ChatModel chatModel;
    @MockBean KnowledgeAssetService knowledge;
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private long actor;
    private long other;
    private long student;
    private long source;
    private long section;
    private String marker;
    private Set<String> ownedPaths;

    @BeforeEach void fixture() {
        ownedPaths = ConcurrentHashMap.newKeySet();
        doAnswer(invocation -> {
            FileStorageService.StoredFile value = (FileStorageService.StoredFile) invocation.callRealMethod();
            ownedPaths.add(value.relativePath());
            return value;
        }).when(storage).store(any());
        doAnswer(invocation -> {
            FileStorageService.ImageAsset value = (FileStorageService.ImageAsset) invocation.callRealMethod();
            storage.resolveOwnedRelativePathFromUrl(value.originalUrl()).ifPresent(ownedPaths::add);
            value.variants().values().forEach(url -> storage.resolveOwnedRelativePathFromUrl(url).ifPresent(ownedPaths::add));
            return value;
        }).when(storage).storeImageWithVariants(any());
        marker = "tw_" + UUID.randomUUID().toString().substring(0, 8);
        actor = user(marker + "_t", "TEACHER");
        other = user(marker + "_o", "TEACHER");
        student = user(marker + "_s", "STUDENT");
        source = jdbc.queryForObject("INSERT INTO course(title,teacher_id,status,created_at) VALUES (?,?,1,now()) RETURNING id",
            Long.class, marker + " source", actor);
        section = jdbc.queryForObject("INSERT INTO section(course_id,title,sort,created_at) VALUES (?, 'source section',1,now()) RETURNING id",
            Long.class, source);
        when(knowledge.isIndexingEnabled()).thenReturn(true);
        when(knowledge.autoIndexResourceFile(any(), eq(actor))).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return null;
        });
    }

    @AfterEach void cleanup() throws Exception {
        // Every selected row belongs to this test's freshly created actor identities.
        for (Long id : jdbc.queryForList("SELECT id FROM course WHERE teacher_id IN (?,?)", Long.class, actor, other)) {
            courses.deleteCourse(id, actor, true);
        }
        jdbc.update("DELETE FROM class_member WHERE class_id IN (SELECT id FROM classroom WHERE teacher_id IN (?,?))", actor, other);
        jdbc.update("DELETE FROM classroom WHERE teacher_id IN (?,?)", actor, other);
        jdbc.update("DELETE FROM teaching_write_receipt WHERE actor_id IN (?,?,?)", actor, other, student);
        jdbc.update("DELETE FROM users WHERE id IN (?,?,?)", actor, other, student);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id IN (?,?,?)", Long.class, actor, other, student)).isZero();
        // Exact synthetic queue identities only. Never run the shared backlog worker.
        for (String path : ownedPaths) {
            if (Files.exists(STORAGE.resolve(path))) {
                // The production processor checks all references while holding the file lock.
                // Courses were removed above; only this test's exact paths can be enqueued.
                cleanupFiles.enqueueRolledBackUpload(path);
            }
            assertThat(Files.exists(STORAGE.resolve(path))).isFalse();
            for (String id : jdbc.queryForList("SELECT id FROM document_file_cleanup WHERE file_path = ?", String.class, path)) {
                jdbc.update("DELETE FROM document_file_cleanup WHERE id = ? AND file_path = ?", id, path);
            }
            assertThat(jdbc.queryForObject("SELECT count(*) FROM document_file_cleanup WHERE file_path = ?", Long.class, path)).isZero();
        }
        System.out.println("[TEACHING-WRITE-FIXTURE] exact cleanup users=0 receipts=0 cleanupJobs=0 files=0 paths=" + ownedPaths.size());
        // This is an exclusive JUnit directory, never the shared application upload root.
        if (Files.exists(STORAGE)) {
            try (var paths = Files.walk(STORAGE)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    if (!path.equals(STORAGE)) Files.deleteIfExists(path);
                }
            }
        }
    }

    @AfterAll static void removeStorage() throws Exception { Files.deleteIfExists(STORAGE); }

    @Test void fourJsonOperationsReplayTheirExactIdsAndLookupOnlyReturnsTheActorsReceipt() throws Exception {
        var operations = List.of(
            new Call("/api/courses", "{\"title\":\"" + marker + " new\",\"status\":0}", "COURSE_CREATE"),
            new Call("/api/classes", "{\"name\":\"" + marker + " class\"}", "CLASS_CREATE"),
            new Call("/api/sections", "{\"courseId\":" + source + ",\"title\":\"created section\",\"sort\":2}", "SECTION_CREATE"),
            new Call("/api/courses/" + source + "/clone", "{}", "COURSE_CLONE"));
        for (Call call : operations) {
            String key = key();
            JsonNode first = post(call.path(), key, call.body());
            JsonNode replay = post(call.path(), key, call.body());
            assertThat(first.path("code").asInt()).isZero();
            assertThat(replay.path("data").path("id").asLong()).isEqualTo(first.path("data").path("id").asLong());
            JsonNode own = get(key, actor, "TEACHER");
            assertThat(own.path("data").path("state").asText()).isEqualTo("COMPLETED");
            assertThat(own.path("data").path("operation").asText()).isEqualTo(call.operation());
            assertThat(own.path("data").path("resultId").asLong()).isEqualTo(first.path("data").path("id").asLong());
            JsonNode foreign = get(key, other, "TEACHER");
            assertThat(foreign.path("data").path("state").asText()).isEqualTo("UNCONFIRMED");
            assertThat(foreign.path("data").path("resultId").isNull()).isTrue();
        }
        assertThat(receiptCount()).isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_member WHERE user_id = ?", Long.class, actor)).isEqualTo(1);
    }

    @Test void unkeyedRequestsRetainAllSixLegacyContractsWithoutReceipts() throws Exception {
        for (Call call : List.of(
            new Call("/api/courses", "{\"title\":\"legacy course\"}", ""),
            new Call("/api/classes", "{\"name\":\"legacy class\"}", ""),
            new Call("/api/sections", "{\"courseId\":" + source + ",\"title\":\"legacy section\"}", ""),
            new Call("/api/courses/" + source + "/clone", "{}", ""))) {
            JsonNode result = post(call.path(), null, call.body());
            assertThat(result.path("code").asInt()).isZero();
            assertThat(result.path("data").path("id").asLong()).isPositive();
        }
        assertThat(upload(null, "legacy".getBytes(StandardCharsets.UTF_8)).path("code").asInt()).isZero();
        assertThat(cover(null, image()).path("code").asInt()).isZero();
        assertThat(receiptCount()).isZero();
    }

    @Test void explicitTeacherParametersArePartOfTheStrictRequestIdentity() throws Exception {
        String key = key();
        long id = post("/api/courses/" + source + "/clone", key, "{}").path("data").path("id").asLong();
        // The legacy service ignores non-admin target overrides. A changed explicit
        // parameter is still a different keyed input and must not silently replay.
        assertThat(post("/api/courses/" + source + "/clone", key,
            "{\"targetTeacherId\":" + actor + "}").path("code").asInt()).isEqualTo(409);
        assertThat(post("/api/courses/" + source + "/clone", key,
            "{\"targetTeacherId\":" + other + "}").path("code").asInt()).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT teacher_id FROM course WHERE id = ?", Long.class, id)).isEqualTo(actor);
        assertThat(receiptCount()).isEqualTo(1);
    }

    @Test void concurrentSameKeyCreatesOnlyOneCourse() throws Exception {
        String key = key();
        String body = "{\"title\":\"" + marker + " concurrent\"}";
        List<CompletableFuture<JsonNode>> calls = new ArrayList<>();
        for (int i = 0; i < 4; i++) calls.add(CompletableFuture.supplyAsync(() -> {
            try { return post("/api/courses", key, body); }
            catch (Exception failure) { throw new RuntimeException(failure); }
        }));
        long id = calls.get(0).join().path("data").path("id").asLong();
        for (var call : calls) {
            assertThat(call.join().path("code").asInt()).isZero();
            assertThat(call.join().path("data").path("id").asLong()).isEqualTo(id);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM course WHERE title = ?", Long.class, marker + " concurrent")).isEqualTo(1);
        assertThat(receiptCount()).isEqualTo(1);
    }

    @Test void changedPayloadOrOperationConflictsWithoutCreatingAnotherObject() throws Exception {
        String key = key();
        assertThat(post("/api/courses", key, "{\"title\":\"first\"}").path("code").asInt()).isZero();
        assertThat(post("/api/courses", key, "{\"title\":\"changed\"}").path("code").asInt()).isEqualTo(409);
        assertThat(post("/api/classes", key, "{\"name\":\"other operation\"}").path("code").asInt()).isEqualTo(409);
        assertThat(receiptCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM classroom WHERE teacher_id = ?", Long.class, actor)).isZero();
    }

    @Test void changedManagementPermissionStillRejectsAndStudentsCannotQuery() throws Exception {
        String key = key();
        long id = post("/api/courses", key, "{\"title\":\"permission result\"}").path("data").path("id").asLong();
        jdbc.update("UPDATE course SET teacher_id = ? WHERE id = ?", other, id);
        assertThat(get(key, actor, "TEACHER").path("code").asInt()).isEqualTo(404);
        var studentResponse = raw("GET", "/api/teaching-writes/" + key, null, null, student, "STUDENT", null);
        assertThat(studentResponse.statusCode()).isEqualTo(403);
        assertThat(post("/api/courses", key, "{\"title\":\"permission result\"}").path("code").asInt()).isEqualTo(404);
        assertThat(receiptCount()).isEqualTo(1);
    }

    @Test void deletedResultIsTerminalAndDeletedCloneSourceDoesNotBlockAnExistingResult() throws Exception {
        String cloneKey = key();
        long cloneId = post("/api/courses/" + source + "/clone", cloneKey, "{}").path("data").path("id").asLong();
        courses.deleteCourse(source, actor, false);
        assertThat(post("/api/courses/" + source + "/clone", cloneKey, "{}").path("data").path("id").asLong()).isEqualTo(cloneId);
        courses.deleteCourse(cloneId, actor, false);
        assertThat(get(cloneKey, actor, "TEACHER").path("data").path("state").asText()).isEqualTo("RESULT_DELETED");
        assertThat(post("/api/courses/" + source + "/clone", cloneKey, "{}").path("code").asInt()).isEqualTo(410);
        assertThat(receiptCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM course WHERE teacher_id = ?", Long.class, actor)).isZero();
    }

    @Test void uploadReplaysNoFileOrIndexAndDifferentBytesWithTheSameMetadataConflict() throws Exception {
        String key = key();
        JsonNode first = upload(key, "abc".getBytes(StandardCharsets.UTF_8));
        JsonNode replay = upload(key, "abc".getBytes(StandardCharsets.UTF_8));
        assertThat(first.path("code").asInt()).isZero();
        assertThat(replay.path("data").path("id").asLong()).isEqualTo(first.path("data").path("id").asLong());
        assertThat(replay.path("data").path("indexingStatus").isNull()).isTrue();
        assertThat(get(key, actor, "TEACHER").path("data").path("state").asText()).isEqualTo("COMPLETED");
        assertThat(upload(key, "xyz".getBytes(StandardCharsets.UTF_8)).path("code").asInt()).isEqualTo(409);
        assertThat(fileCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM resource WHERE course_id = ?", Long.class, source)).isEqualTo(1);
        verify(storage, times(1)).store(any());
        verify(knowledge, times(1)).autoIndexResourceFile(any(), eq(actor));
    }

    @Test void concurrentUploadStoresOneFileAndIndexesOnlyTheFirstCommit() throws Exception {
        String key = key();
        var first = CompletableFuture.supplyAsync(() -> {
            try { return upload(key, "concurrent bytes".getBytes(StandardCharsets.UTF_8)); }
            catch (Exception failure) { throw new RuntimeException(failure); }
        });
        var second = CompletableFuture.supplyAsync(() -> {
            try { return upload(key, "concurrent bytes".getBytes(StandardCharsets.UTF_8)); }
            catch (Exception failure) { throw new RuntimeException(failure); }
        });
        JsonNode a = first.join(); JsonNode b = second.join();
        assertThat(a.path("code").asInt()).isZero();
        assertThat(b.path("code").asInt()).isZero();
        assertThat(a.path("data").path("id").asLong()).isEqualTo(b.path("data").path("id").asLong());
        assertThat(fileCount()).isEqualTo(1);
        assertThat(receiptCount()).isEqualTo(1);
        verify(storage, times(1)).store(any());
        verify(knowledge, times(1)).autoIndexResourceFile(any(), eq(actor));
    }

    @Test void foreignUploadIsDeniedBeforeFingerprintOrStorage() {
        MockMultipartFile file = spy(new MockMultipartFile("file", "sample.txt", "text/plain", new byte[] {1}));
        assertThatThrownBy(() -> service.upload(key(), file, source, null, "TEXT", other, false))
            .isInstanceOfSatisfying(BizException.class, failure -> assertThat(failure.getCode()).isEqualTo(404));
        try { verify(file, never()).getInputStream(); } catch (Exception impossible) { throw new AssertionError(impossible); }
        verify(storage, never()).store(any());
        assertThat(receiptCount()).isZero();
    }

    @Test void coverReplayKeepsExactlyOneOriginalAndVariantGroup() throws Exception {
        String key = key();
        byte[] image = image();
        JsonNode first = cover(key, image);
        JsonNode replay = cover(key, image);
        assertThat(first.path("code").asInt()).isZero();
        assertThat(replay.path("data").path("id").asLong()).isEqualTo(first.path("data").path("id").asLong());
        assertThat(first.path("data").path("cover").asText()).isEqualTo(replay.path("data").path("cover").asText());
        assertThat(fileCount()).isEqualTo(4);
        verify(storage, times(1)).storeImageWithVariants(any());
        assertThat(receiptCount()).isEqualTo(1);
    }

    @Test void receiptInsertionFailureRollsBackJsonBusinessRowsAndTeacherMembership() {
        doThrow(new DataIntegrityViolationException("synthetic receipt failure")).when(receipts)
            .insert(eq(actor), any(), anyString(), anyString(), anyString(), anyLong());
        assertThatThrownBy(() -> service.createClass(key(), actor, false, null, "rollback class", "fixture"))
            .isInstanceOf(DataIntegrityViolationException.class);
        Course course = new Course(); course.setTitle("rollback course");
        assertThatThrownBy(() -> service.createCourse(key(), course, actor, false)).isInstanceOf(DataIntegrityViolationException.class);
        Section value = new Section(); value.setCourseId(source); value.setTitle("rollback section");
        assertThatThrownBy(() -> service.createSection(key(), value, actor, false)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> service.cloneCourse(key(), source, actor, false, null)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM classroom WHERE teacher_id = ?", Long.class, actor)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM class_member WHERE user_id = ?", Long.class, actor)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM course WHERE teacher_id = ?", Long.class, actor)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM section WHERE course_id = ?", Long.class, source)).isEqualTo(1);
        assertThat(receiptCount()).isZero();
    }

    @Test void receiptFailureRollsBackNewUploadAndItsFile() throws Exception {
        failReceipt(false);
        assertThat(upload(key(), "rollback".getBytes(StandardCharsets.UTF_8)).path("code").asInt()).isEqualTo(500);
        assertThat(fileCount()).isZero();
        assertNoCleanupJobs();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM resource WHERE course_id = ?", Long.class, source)).isZero();
        assertThat(receiptCount()).isZero();
        verify(knowledge, never()).autoIndexResourceFile(any(), any());
    }

    @Test void finalTransactionFailureRollsBackResourceReceiptAndFile() throws Exception {
        failReceipt(true);
        assertThat(upload(key(), "commit-stage".getBytes(StandardCharsets.UTF_8)).path("code").asInt()).isEqualTo(500);
        assertThat(fileCount()).isZero();
        assertNoCleanupJobs();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM resource WHERE course_id = ?", Long.class, source)).isZero();
        assertThat(receiptCount()).isZero();
        verify(knowledge, never()).autoIndexResourceFile(any(), any());
    }

    @Test void outerTransactionFailureRollsBackCoverOriginalVariantsAndCourse() throws Exception {
        failReceipt(true);
        assertThat(cover(key(), image()).path("code").asInt()).isEqualTo(500);
        assertThat(fileCount()).isZero();
        assertNoCleanupJobs();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM course WHERE teacher_id = ?", Long.class, actor)).isEqualTo(1);
        assertThat(receiptCount()).isZero();
    }

    private void failReceipt(boolean atCommit) {
        doAnswer(invocation -> {
            if (!atCommit) throw new DataIntegrityViolationException("synthetic receipt failure");
            invocation.callRealMethod();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void beforeCommit(boolean readOnly) { throw new IllegalStateException("synthetic final transaction failure"); }
            });
            return null;
        }).when(receipts).insert(eq(actor), any(), anyString(), anyString(), anyString(), anyLong());
    }

    private JsonNode post(String path, String key, String body) throws Exception {
        return json.readTree(raw("POST", path, key, body.getBytes(StandardCharsets.UTF_8), actor, "TEACHER", "application/json").body());
    }
    private JsonNode get(String key, long user, String role) throws Exception {
        return json.readTree(raw("GET", "/api/teaching-writes/" + key, null, null, user, role, null).body());
    }
    private JsonNode upload(String key, byte[] bytes) throws Exception {
        String boundary = "tw-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        part(body, boundary, "courseId", null, null, String.valueOf(source).getBytes(StandardCharsets.UTF_8));
        part(body, boundary, "sectionId", null, null, String.valueOf(section).getBytes(StandardCharsets.UTF_8));
        part(body, boundary, "type", null, null, "TEXT".getBytes(StandardCharsets.UTF_8));
        part(body, boundary, "file", "sample.txt", "text/plain", bytes);
        body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return json.readTree(raw("POST", "/api/resources/upload", key, body.toByteArray(), actor, "TEACHER", "multipart/form-data; boundary=" + boundary).body());
    }
    private JsonNode cover(String key, byte[] image) throws Exception {
        String boundary = "tw-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        part(body, boundary, "course", null, "application/json", ("{\"title\":\"" + marker + " cover\",\"status\":0}").getBytes(StandardCharsets.UTF_8));
        part(body, boundary, "file", "cover.png", "image/png", image);
        body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return json.readTree(raw("POST", "/api/courses/with-cover", key, body.toByteArray(), actor, "TEACHER", "multipart/form-data; boundary=" + boundary).body());
    }
    private void part(ByteArrayOutputStream output, String boundary, String name, String filename, String type, byte[] bytes) throws Exception {
        output.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"" +
            (filename == null ? "" : "; filename=\"" + filename + "\"") + "\r\n" +
            (type == null ? "" : "Content-Type: " + type + "\r\n") + "\r\n").getBytes(StandardCharsets.UTF_8));
        output.write(bytes); output.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }
    private HttpResponse<String> raw(String method, String path, String key, byte[] bytes, long userId, String role, String contentType) throws Exception {
        User user = new User(); user.setId(userId); user.setRole(role);
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(30))
            .header("Authorization", "Bearer " + tokens.generateTokenPair(user).accessToken());
        if (key != null) builder.header("Idempotency-Key", key);
        if (contentType != null) builder.header("Content-Type", contentType);
        return client.send(builder.method(method, bytes == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(bytes)).build(), HttpResponse.BodyHandlers.ofString());
    }
    private long user(String name, String role) {
        return jdbc.queryForObject("INSERT INTO users(username,role,created_at) VALUES (?,?,now()) RETURNING id", Long.class, name, role);
    }
    private void assertNoCleanupJobs() {
        for (String path : ownedPaths) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM document_file_cleanup WHERE file_path = ?", Long.class, path)).isZero();
        }
    }
    private long receiptCount() { return jdbc.queryForObject("SELECT count(*) FROM teaching_write_receipt WHERE actor_id = ?", Long.class, actor); }
    private long fileCount() throws Exception { try (var files = Files.walk(STORAGE)) { return files.filter(Files::isRegularFile).count(); } }
    private String key() { return UUID.randomUUID().toString(); }
    private static Path newStorage() {
        try { return Files.createTempDirectory("teaching-write-pg-"); }
        catch (Exception failure) { throw new ExceptionInInitializerError(failure); }
    }
    private byte[] image() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(16, 12, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return bytes.toByteArray();
    }
    private record Call(String path, String body, String operation) { }
}
