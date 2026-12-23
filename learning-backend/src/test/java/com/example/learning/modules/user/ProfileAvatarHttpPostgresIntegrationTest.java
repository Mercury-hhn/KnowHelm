package com.example.learning.modules.user;

import com.example.learning.common.exception.BizException;
import com.example.learning.config.RedisCacheConfig;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.ProfileAvatarService;
import com.example.learning.security.TokenService;
import com.example.learning.storage.FileStorageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

/** Actual multipart/socket HTTP, JWT, PostgreSQL and local files; external AI is a stub. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.main.allow-bean-definition-overriding=false", "server.address=127.0.0.1"})
@ActiveProfiles("test")
@Import(ProfileAvatarHttpPostgresIntegrationTest.ProductionCacheConfiguration.class)
class ProfileAvatarHttpPostgresIntegrationTest {
    private static final Path ROOT = temporaryRoot();

    @DynamicPropertySource
    static void ownedStorage(DynamicPropertyRegistry registry) {
        registry.add("storage.local-path", ROOT::toString);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProductionCacheConfiguration {
        @Bean CacheManager redisCacheManager(RedisConnectionFactory factory) {
            return new RedisCacheConfig().redisCacheManager(factory);
        }
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired TokenService tokens;
    @Autowired ProfileAvatarService avatars;
    @Autowired PlatformTransactionManager transactions;
    @Autowired CacheManager caches;
    @SpyBean FileStorageService storage;
    @MockBean ChatModel chatModel;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final List<Long> ownedUsers = new ArrayList<>();
    private final List<Long> ownedCourses = new ArrayList<>();
    private final Set<String> ownedPaths = ConcurrentHashMap.newKeySet();
    private String marker;
    private long owner;
    private long peer;
    private long teacher;
    private String ownerToken;
    private String peerToken;
    private String teacherToken;

    @BeforeEach
    void fixture() {
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo("learning_core_20261030");
        assertThat(jdbc.queryForObject("SELECT inet_server_port()", Integer.class)).isEqualTo(55438);
        marker = "avatar_pg_" + UUID.randomUUID().toString().replace("-", "");
        owner = user("owner");
        peer = user("peer");
        teacher = user("teacher", "TEACHER");
        ownerToken = token(owner);
        peerToken = token(peer);
        teacherToken = token(teacher, "TEACHER");
    }

    @AfterEach
    void removeOnlyOwnedFixture() throws Exception {
        reset(storage);
        for (long id : ownedCourses) {
            assertThat(jdbc.update("DELETE FROM course WHERE id=? AND teacher_id=? AND title=?",
                id, teacher, marker + "_private_reference")).isEqualTo(1);
        }
        for (long id : ownedUsers) {
            caches.getCache("userStatus").evict(id);
            assertThat(jdbc.update("DELETE FROM users WHERE id=? AND username LIKE ?", id, marker + "%"))
                .isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id=?", Long.class, id)).isZero();
        }
        try (var paths = Files.walk(ROOT)) {
            paths.filter(Files::isRegularFile).forEach(path -> ownedPaths.add(ROOT.relativize(path).toString().replace('\\', '/')));
        }
        for (String path : ownedPaths) {
            assertThat(path).matches("avatars/[0-9]+/[a-f0-9]{32}\\.png");
            jdbc.update("DELETE FROM document_file_cleanup WHERE file_path=?", path);
        }
        try (var paths = Files.walk(ROOT)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                assertThat(path.normalize()).startsWith(ROOT);
                if (!path.equals(ROOT)) Files.deleteIfExists(path);
            }
        }
        assertThat(fileCount()).isZero();
    }

    @Test
    void realMultipartNormalizesReadsAndReplaysWithoutGrantingOtherAccountsFileAccess() throws Exception {
        MockMultipartFile original = image("png", Color.BLUE, 800, 400);
        JsonNode saved = saved(upload(original, "", ownerToken));
        String avatar = remember(saved.path("avatar").asText());
        assertThat(saved.path("id").asLong()).isEqualTo(owner);
        assertThat(saved.has("passwordHash")).isFalse();
        assertThat(avatar).matches("/files/avatars/" + owner + "/[a-f0-9]{32}\\.png");
        assertThat(fileCount()).isEqualTo(1);

        HttpResponse<byte[]> picture = get("/api/auth/profile/avatar", ownerToken);
        assertThat(picture.statusCode()).isEqualTo(200);
        assertThat(picture.headers().firstValue("Content-Type")).contains("image/png");
        assertThat(picture.headers().firstValue("Cache-Control")).contains("private, no-store");
        assertThat(picture.headers().firstValue("X-Content-Type-Options")).contains("nosniff");
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(picture.body()));
        assertThat(decoded.getWidth()).isEqualTo(512);
        assertThat(decoded.getHeight()).isEqualTo(256);
        assertThat(decoded.getRGB(0, 0)).isEqualTo(Color.BLUE.getRGB());
        assertThat(json.readTree(get("/api/auth/profile", ownerToken).body()).path("data").path("avatar").asText())
            .isEqualTo(avatar);
        assertThat(saved(upload(original, "", ownerToken)).path("avatar").asText()).isEqualTo(avatar);
        assertThat(fileCount()).isEqualTo(1);

        assertThat(get("/api/auth/profile/avatar", null).statusCode()).isEqualTo(403);
        assertThat(upload(original, "", null).statusCode()).isEqualTo(403);
        assertThat(get("/api/auth/profile/avatar", peerToken).statusCode()).isEqualTo(404);
        assertThat(code(get(avatar, peerToken))).isEqualTo(403);
        assertThat(code(get(avatar, ownerToken))).isEqualTo(403);
        long course = jdbc.queryForObject("INSERT INTO course(title,teacher_id,cover,status,created_at) VALUES (?,?,?,1,now()) RETURNING id",
            Long.class, marker + "_private_reference", teacher, avatar);
        ownedCourses.add(course);
        assertThat(code(get(avatar, teacherToken))).isEqualTo(403);
        String encodedAvatar = avatar.replace("/avatars/", "/%61vatars/");
        jdbc.update("UPDATE course SET cover=? WHERE id=?", encodedAvatar, course);
        assertThat(code(get(encodedAvatar, teacherToken))).isEqualTo(403);
        assertThat(code(get("/api/auth/profile/avatar?userId=" + owner, peerToken))).isEqualTo(400);
        assertThat(code(upload(original, "", peerToken, Map.of("userId", Long.toString(owner))))).isEqualTo(400);
        assertThat(code(upload(original, "", peerToken, Map.of("expectedAvatar", avatar)))).isEqualTo(400);
        assertThat(avatarInDatabase(owner)).isEqualTo(avatar);
        assertThat(avatarInDatabase(peer)).isNull();
        assertThat(fileCount()).isEqualTo(1);
    }

    @Test
    void unsupportedOldAndForeignReferencesDoNotBecomeAnAuthenticatedFileReadBypass() throws Exception {
        String ownerAvatar = remember(avatars.save(owner, image("png", Color.RED, 30, 30), "").getAvatar());
        jdbc.update("UPDATE users SET avatar=? WHERE id=?", ownerAvatar, peer);
        assertThat(get("/api/auth/profile/avatar", peerToken).statusCode()).isEqualTo(404);
        String ordinary = storage.saveBytes(image("png", Color.GREEN, 20, 20).getBytes(), "ordinary.png", "image/png");
        Path ordinaryFile = ROOT.resolve(storage.resolveOwnedRelativePathFromUrl(ordinary).orElseThrow());
        try {
            jdbc.update("UPDATE users SET avatar=? WHERE id=?", ordinary, peer);
            assertThat(get("/api/auth/profile/avatar", peerToken).statusCode()).isEqualTo(404);
        } finally {
            jdbc.update("UPDATE users SET avatar=NULL WHERE id=?", peer);
            Files.deleteIfExists(ordinaryFile);
        }
        String oldExternal = "https://example.invalid/legacy-avatar.jpg";
        jdbc.update("UPDATE users SET avatar=? WHERE id=?", oldExternal, peer);
        assertThat(get("/api/auth/profile/avatar", peerToken).statusCode()).isEqualTo(404);
        JsonNode replaced = saved(upload(image("jpg", Color.ORANGE, 80, 40), oldExternal, peerToken));
        String peerAvatar = remember(replaced.path("avatar").asText());
        assertThat(peerAvatar).startsWith("/files/avatars/" + peer + "/").endsWith(".png");
        assertThat(get("/api/auth/profile/avatar", peerToken).headers().firstValue("Content-Type")).contains("image/png");
        assertThat(avatarInDatabase(owner)).isEqualTo(ownerAvatar);
    }

    @Test
    void invalidMultipartRequestsNeverChangeTheStoredReferenceOrCreateFiles() throws Exception {
        List<MockMultipartFile> invalid = List.of(
            new MockMultipartFile("file", "empty.png", "image/png", new byte[0]),
            new MockMultipartFile("file", "payload.svg", "image/svg+xml", new byte[] {1}),
            new MockMultipartFile("file", "spoof.png", "image/jpeg", image("png", Color.RED, 2, 2).getBytes()),
            new MockMultipartFile("file", "fake.png", "image/png", new byte[] {1, 2, 3}),
            new MockMultipartFile("file", "oversized.png", "image/png", new byte[5 * 1024 * 1024 + 1]));
        for (MockMultipartFile file : invalid) assertThat(code(upload(file, "", ownerToken))).isEqualTo(400);
        String boundary = "AvatarMissingFile";
        String body = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"expectedAvatar\"\r\n\r\n\r\n--" + boundary + "--\r\n";
        HttpRequest missingFile = HttpRequest.newBuilder(uri("/api/auth/profile/avatar"))
            .timeout(Duration.ofSeconds(15)).header("Authorization", "Bearer " + ownerToken)
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        assertThat(code(http.send(missingFile, HttpResponse.BodyHandlers.ofByteArray()))).isEqualTo(400);
        assertThat(avatarInDatabase(owner)).isNull();
        assertThat(fileCount()).isZero();
    }

    @Test
    void missingCurrentFileIs404AndAnExplicitMatchingReplacementRepairsIt() throws Exception {
        MockMultipartFile picture = image("png", Color.BLUE, 20, 20);
        String original = remember(saved(upload(picture, "", ownerToken)).path("avatar").asText());
        Files.delete(path(original));
        assertThat(get("/api/auth/profile/avatar", ownerToken).statusCode()).isEqualTo(404);
        assertThat(avatarInDatabase(owner)).isEqualTo(original);
        String repaired = remember(saved(upload(picture, original, ownerToken)).path("avatar").asText());
        assertThat(repaired).isNotEqualTo(original);
        assertThat(get("/api/auth/profile/avatar", ownerToken).statusCode()).isEqualTo(200);
        assertThat(fileCount()).isEqualTo(1);
    }

    @Test
    void concurrentDifferentPicturesUseExpectedReferenceWithoutLostUpdates() throws Exception {
        ConcurrentResult result = holdFirstAvatarThenSend(image("png", Color.BLUE, 40, 40), "",
            uploadRequest(image("png", Color.RED, 40, 40), "", ownerToken, Map.of()));
        assertThat(code(result.response())).isEqualTo(409);
        assertThat(avatarInDatabase(owner)).isEqualTo(result.avatar());
        assertThat(fileCount()).isEqualTo(1);
        assertThat(saved(upload(image("png", Color.BLUE, 40, 40), "", ownerToken)).path("avatar").asText())
            .isEqualTo(result.avatar());
        assertThat(fileCount()).isEqualTo(1);
    }

    @Test
    void nicknameWriteWaitsForAvatarCommitAndKeepsBothSavedFields() throws Exception {
        HttpRequest nickname = HttpRequest.newBuilder(uri("/api/auth/profile"))
            .timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + ownerToken)
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString("{\"nickname\":\"Concurrent nickname\"}")).build();
        ConcurrentResult result = holdFirstAvatarThenSend(image("png", Color.GREEN, 30, 30), "", nickname);
        JsonNode updated = saved(result.response());
        assertThat(updated.path("avatar").asText()).isEqualTo(result.avatar());
        assertThat(updated.path("nickname").asText()).isEqualTo("Concurrent nickname");
        assertThat(avatarInDatabase(owner)).isEqualTo(result.avatar());
        assertThat(jdbc.queryForObject("SELECT nickname FROM users WHERE id=?", String.class, owner)).isEqualTo("Concurrent nickname");
        assertThat(fileCount()).isEqualTo(1);
    }

    @Test
    void rollbackAndStorageFailureKeepThePreviousAvatarAndReclaimOnlyTheNewFile() throws Exception {
        String original = remember(avatars.save(owner, image("png", Color.BLUE, 30, 30), "").getAvatar());
        Set<String> rolledBack = ConcurrentHashMap.newKeySet();
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            String uploaded = avatars.save(owner, imageUnchecked(Color.RED), original).getAvatar();
            rolledBack.add(remember(uploaded));
            throw new IllegalStateException("synthetic outer rollback");
        })).isInstanceOf(IllegalStateException.class).hasMessage("synthetic outer rollback");
        assertThat(rolledBack).hasSize(1);
        assertThat(avatarInDatabase(owner)).isEqualTo(original);
        for (String url : rolledBack) assertThat(Files.exists(path(url))).isFalse();
        assertThat(Files.exists(path(original))).isTrue();
        assertThat(fileCount()).isEqualTo(1);

        doThrow(new BizException(500, "synthetic avatar storage failure"))
            .when(storage).saveAvatarBytes(eq(owner), any(byte[].class));
        assertThat(code(upload(image("png", Color.GREEN, 30, 30), original, ownerToken))).isEqualTo(500);
        assertThat(avatarInDatabase(owner)).isEqualTo(original);
        assertThat(fileCount()).isEqualTo(1);
    }

    @Test
    void committedReplacementKeepsAnOldFileWhileAnotherRealReferenceStillExists() throws Exception {
        String original = remember(avatars.save(owner, image("png", Color.BLUE, 30, 30), "").getAvatar());
        jdbc.update("UPDATE users SET avatar=? WHERE id=?", original, peer);
        String replacement = remember(saved(upload(image("png", Color.RED, 30, 30), original, ownerToken)).path("avatar").asText());
        assertThat(replacement).isNotEqualTo(original);
        assertThat(avatarInDatabase(owner)).isEqualTo(replacement);
        assertThat(avatarInDatabase(peer)).isEqualTo(original);
        assertThat(Files.exists(path(original))).isTrue();
        assertThat(Files.exists(path(replacement))).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM document_file_cleanup WHERE file_path=?",
            Long.class, storage.resolveOwnedRelativePathFromUrl(original).orElseThrow())).isEqualTo(1);
        assertThat(get("/api/auth/profile/avatar", peerToken).statusCode()).isEqualTo(404);
    }

    private ConcurrentResult holdFirstAvatarThenSend(MockMultipartFile firstImage, String expected,
                                                     HttpRequest competingRequest) throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        CountDownLatch saved = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger firstPid = new AtomicInteger();
        var first = executor.submit(() -> new TransactionTemplate(transactions).execute(status -> {
            firstPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
            String avatar = remember(avatars.save(owner, firstImage, expected).getAvatar());
            saved.countDown();
            try {
                if (!release.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("synthetic transaction release timeout");
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(ex);
            }
            return avatar;
        }));
        java.util.concurrent.CompletableFuture<HttpResponse<byte[]>> competing = null;
        try {
            assertThat(saved.await(10, TimeUnit.SECONDS)).isTrue();
            competing = http.sendAsync(competingRequest, HttpResponse.BodyHandlers.ofByteArray());
            boolean blocked = false;
            long deadline = System.nanoTime() + Duration.ofSeconds(6).toNanos();
            while (!blocked && System.nanoTime() < deadline) {
                blocked = Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                      WHERE ? = ANY(pg_blocking_pids(pid)) AND wait_event_type='Lock')
                    """, Boolean.class, firstPid.get()));
                if (!blocked) Thread.sleep(25);
            }
            assertThat(blocked).as("the actual HTTP write waits on the owned user's row lock").isTrue();
            assertThat(competing.isDone()).isFalse();
            release.countDown();
            String avatar = first.get(15, TimeUnit.SECONDS);
            return new ConcurrentResult(avatar, competing.get(15, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            try { first.get(20, TimeUnit.SECONDS); }
            finally {
                try {
                    if (competing != null) competing.get(20, TimeUnit.SECONDS);
                } finally {
                    executor.shutdownNow();
                    assertThat(executor.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
                }
            }
        }
    }

    private HttpResponse<byte[]> upload(MockMultipartFile file, String expected, String token) throws Exception {
        return upload(file, expected, token, Map.of());
    }

    private HttpResponse<byte[]> upload(MockMultipartFile file, String expected, String token, Map<String, String> extra) throws Exception {
        return http.send(uploadRequest(file, expected, token, extra), HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpRequest uploadRequest(MockMultipartFile file, String expected, String token, Map<String, String> extra) throws IOException {
        String boundary = "AvatarBoundary" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        formField(body, boundary, "expectedAvatar", expected);
        for (var field : extra.entrySet()) formField(body, boundary, field.getKey(), field.getValue());
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + file.getOriginalFilename()
            + "\"\r\nContent-Type: " + file.getContentType() + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(file.getBytes());
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest.Builder request = HttpRequest.newBuilder(uri("/api/auth/profile/avatar"))
            .timeout(Duration.ofSeconds(20)).header("Content-Type", "multipart/form-data; boundary=" + boundary);
        if (token != null) request.header("Authorization", "Bearer " + token);
        return request.POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
    }

    private void formField(ByteArrayOutputStream body, String boundary, String name, String value) throws IOException {
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
            + value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    private HttpResponse<byte[]> get(String path, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(15));
        if (token != null) request.header("Authorization", "Bearer " + token);
        return http.send(request.GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private JsonNode saved(HttpResponse<byte[]> response) throws IOException {
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode parsed = json.readTree(response.body());
        assertThat(parsed.path("code").asInt(-1)).isZero();
        return parsed.path("data");
    }

    private int code(HttpResponse<byte[]> response) throws IOException {
        return json.readTree(response.body()).path("code").asInt(-1);
    }

    private MockMultipartFile image(String format, Color color, int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, format, bytes);
        image.flush();
        return new MockMultipartFile("file", "avatar." + format, "png".equals(format) ? "image/png" : "image/jpeg", bytes.toByteArray());
    }

    private MockMultipartFile imageUnchecked(Color color) {
        try { return image("png", color, 30, 30); }
        catch (IOException ex) { throw new IllegalStateException(ex); }
    }

    private String remember(String url) {
        ownedPaths.add(storage.resolveOwnedRelativePathFromUrl(url).orElseThrow());
        return url;
    }

    private Path path(String url) {
        return ROOT.resolve(storage.resolveOwnedRelativePathFromUrl(url).orElseThrow());
    }

    private String avatarInDatabase(long id) {
        return jdbc.queryForObject("SELECT avatar FROM users WHERE id=?", String.class, id);
    }

    private long fileCount() throws IOException {
        try (var files = Files.walk(ROOT)) { return files.filter(Files::isRegularFile).count(); }
    }

    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }

    private long user(String suffix) {
        return user(suffix, "STUDENT");
    }

    private long user(String suffix, String role) {
        long id = jdbc.queryForObject("INSERT INTO users(username,role,nickname,created_at) VALUES (?,?,?,now()) RETURNING id",
            Long.class, marker + "_" + suffix, role, "Original " + suffix);
        ownedUsers.add(id);
        return id;
    }

    private String token(long id) {
        return token(id, "STUDENT");
    }

    private String token(long id, String role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        return tokens.generateTokenPair(user).accessToken();
    }

    private static Path temporaryRoot() {
        try { return Files.createTempDirectory("profile-avatar-http-").toAbsolutePath().normalize(); }
        catch (IOException ex) { throw new IllegalStateException(ex); }
    }

    private record ConcurrentResult(String avatar, HttpResponse<byte[]> response) { }
}
