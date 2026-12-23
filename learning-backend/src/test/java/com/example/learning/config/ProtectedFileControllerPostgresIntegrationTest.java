package com.example.learning.config;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real JWT, mapper and PostgreSQL authorization coverage for protected course files. */
class ProtectedFileControllerPostgresIntegrationTest extends AbstractIntegrationTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TokenService tokenService;
    @Autowired private FileStorageService storage;
    @Value("${storage.local-path}") private String storageRoot;

    private long teacherId;
    private long enrolledStudentId;
    private long outsiderId;
    private long courseId;
    private String relativePath;

    @BeforeEach
    void createFixture() throws Exception {
        removeStaleFixtures();
        String key = "protected_file_" + UUID.randomUUID().toString().replace("-", "");
        teacherId = insertUser(key + "_teacher", "TEACHER");
        enrolledStudentId = insertUser(key + "_student", "STUDENT");
        outsiderId = insertUser(key + "_outsider", "STUDENT");
        courseId = jdbc.queryForObject("""
            INSERT INTO course (title, teacher_id, status, created_at)
            VALUES (?, ?, 1, now()) RETURNING id
            """, Long.class, "Protected resource", teacherId);
        jdbc.update("INSERT INTO enroll (user_id, course_id, created_at) VALUES (?, ?, now())",
            enrolledStudentId, courseId);
        relativePath = "protected-tests/" + key + ".pdf";
        Path target = Paths.get(storageRoot).toAbsolutePath().normalize().resolve(relativePath).normalize();
        Files.createDirectories(target.getParent());
        Files.write(target, new byte[]{37, 80, 68, 70, 45, 49});
        String url = "/files/" + relativePath;
        jdbc.update("INSERT INTO resource (course_id, type, url, size, created_at) VALUES (?, ?, ?, ?, now())",
            courseId, "pdf", url, 6L);
    }

    @AfterEach
    void removeFixture() throws Exception {
        if (teacherId != 0 || enrolledStudentId != 0 || outsiderId != 0) {
            if (courseId != 0) {
                jdbc.update("DELETE FROM course WHERE id = ?", courseId);
            }
            jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", teacherId, enrolledStudentId, outsiderId);
        }
        if (relativePath != null) {
            storage.deleteStoredFile(relativePath);
        }
    }

    @Test
    void protectedResourceEnforcesAnonymousCrossUserEnrollmentAndMediaContracts() throws Exception {
        String url = "/files/" + relativePath;
        mockMvc.perform(get(url))
            .andExpect(status().isForbidden());
        mockMvc.perform(get(url).with(bearer(outsiderId)))
            .andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("\"code\":403")));
        mockMvc.perform(get(url).with(bearer(enrolledStudentId)))
            .andExpect(status().isOk())
            .andExpect(content().bytes(new byte[]{37, 80, 68, 70, 45, 49}))
            .andExpect(header().string("Cache-Control", "private, no-store"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"));
        mockMvc.perform(get(url).with(bearer(teacherId)))
            .andExpect(status().isOk());

        TokenService.TokenPair refresh = token(outsiderId);
        mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + refresh.refreshToken()))
            .andExpect(status().isUnauthorized());
    }

    private RequestPostProcessor bearer(long userId) {
        return request -> {
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token(userId).accessToken());
            return request;
        };
    }

    private TokenService.TokenPair token(long userId) {
        User user = new User();
        user.setId(userId);
        user.setRole(userId == teacherId ? "TEACHER" : "STUDENT");
        return tokenService.generateTokenPair(user);
    }

    private long insertUser(String username, String role) {
        return jdbc.queryForObject("""
            INSERT INTO users (username, email, role, nickname, created_at)
            VALUES (?, ?, ?, ?, now()) RETURNING id
        """, Long.class, username, username + "@example.test", role, username);
    }

    private void removeStaleFixtures() throws Exception {
        jdbc.update("DELETE FROM course WHERE teacher_id IN (SELECT id FROM users WHERE username LIKE 'protected_file_%')");
        jdbc.update("DELETE FROM users WHERE username LIKE 'protected_file_%'");
        Path root = Paths.get(storageRoot).toAbsolutePath().normalize().resolve("protected-tests");
        if (Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                    try { Files.deleteIfExists(path); } catch (java.io.IOException ignored) { }
                });
            }
        }
    }
}
