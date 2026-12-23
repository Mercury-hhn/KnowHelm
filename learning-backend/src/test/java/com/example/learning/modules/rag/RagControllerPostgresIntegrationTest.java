package com.example.learning.modules.rag;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real JWT, multipart, PostgreSQL and pgvector coverage for RAG document upload. */
@TestPropertySource(properties = "rag.mock=false")
class RagControllerPostgresIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private TokenService tokenService;

    @Autowired
    @Qualifier("pgJdbcTemplate")
    private JdbcTemplate jdbc;

    @Autowired
    private FileStorageService storage;

    @MockBean
    private EmbeddingModel embeddingModel;

    private long teacherId;
    private long enrolledStudentId;
    private long outsiderId;
    private long courseId;
    private long classId;
    private String fixturePrefix;

    @BeforeEach
    void createFixture() {
        fixturePrefix = "rag_http_" + UUID.randomUUID().toString().replace("-", "");
        when(embeddingModel.embed(anyList())).thenAnswer(invocation -> {
            List<?> texts = invocation.getArgument(0);
            List<float[]> embeddings = new ArrayList<>(texts.size());
            for (int i = 0; i < texts.size(); i++) {
                float[] vector = new float[1536];
                vector[0] = 0.25f;
                vector[1] = (i + 1) / 1000f;
                embeddings.add(vector);
            }
            return embeddings;
        });

        teacherId = insertUser(fixturePrefix + "_teacher", "TEACHER");
        enrolledStudentId = insertUser(fixturePrefix + "_enrolled", "STUDENT");
        outsiderId = insertUser(fixturePrefix + "_outsider", "STUDENT");
        courseId = jdbc.queryForObject("""
            INSERT INTO course (title, description, teacher_id, status, created_at)
            VALUES (?, 'RAG HTTP authorization fixture', ?, 1, now())
            RETURNING id
            """, Long.class, "RAG HTTP " + fixturePrefix, teacherId);
        jdbc.update("INSERT INTO enroll (user_id, course_id, created_at) VALUES (?, ?, now())",
            enrolledStudentId, courseId);
        classId = jdbc.queryForObject("""
            INSERT INTO classroom (name, code, description, teacher_id, created_at)
            VALUES (?, ?, 'RAG HTTP authorization fixture', ?, now())
            RETURNING id
            """, Long.class, "RAG HTTP class " + fixturePrefix, "RAG" + fixturePrefix.substring(8, 18), teacherId);
        jdbc.update("INSERT INTO class_member (class_id, user_id, role, joined_at) VALUES (?, ?, 'STUDENT', now())",
            classId, enrolledStudentId);
    }

    @AfterEach
    void removeFixture() {
        List<String> storedPaths = jdbc.query(
            "SELECT file_path FROM document WHERE user_id IN (?, ?, ?)",
            (rs, rowNum) -> rs.getString(1), teacherId, enrolledStudentId, outsiderId);
        jdbc.update("DELETE FROM qa_chunk WHERE owner_id IN (?, ?, ?)", teacherId, enrolledStudentId, outsiderId);
        jdbc.update("DELETE FROM document WHERE user_id IN (?, ?, ?)", teacherId, enrolledStudentId, outsiderId);
        if (courseId != 0) {
            jdbc.update("DELETE FROM enroll WHERE course_id = ?", courseId);
            jdbc.update("DELETE FROM course WHERE id = ?", courseId);
        }
        if (classId != 0) {
            jdbc.update("DELETE FROM class_member WHERE class_id = ?", classId);
            jdbc.update("DELETE FROM classroom WHERE id = ?", classId);
        }
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", teacherId, enrolledStudentId, outsiderId);
        storedPaths.forEach(path -> {
            if (path != null) {
                storage.deleteStoredFile(path);
            }
        });
    }

    @Test
    void enrolledStudentMultipartUploadUsesJwtAndPersistsPrivateDocument() throws Exception {
        MockMultipartFile file = textFile("enrolled-notes.txt", "向量检索需要可见范围和课程权限。\n".repeat(3));
        TokenService.TokenPair tokens = tokens(enrolledStudentId, "STUDENT");

        String body = mockMvc.perform(multipart("/api/rag/doc/upload")
                .file(file)
                .param("courseId", String.valueOf(courseId))
                .param("classId", String.valueOf(classId))
                .param("visibility", "private")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.status").value("READY"))
            .andExpect(jsonPath("$.data.chunkCount").value(org.hamcrest.Matchers.greaterThan(0)))
            .andReturn()
            .getResponse()
            .getContentAsString();

        long documentId = objectMapper.readTree(body).path("data").path("documentId").asLong();
        assertThat(documentId).isPositive();
        assertThat(jdbc.queryForObject(
            "SELECT user_id FROM document WHERE id = ?", Long.class, documentId)).isEqualTo(enrolledStudentId);
        assertThat(jdbc.queryForObject(
            "SELECT visibility FROM document WHERE id = ?", String.class, documentId)).isEqualTo("private");
        assertThat(jdbc.queryForObject(
            "SELECT class_id FROM document WHERE id = ?", Long.class, documentId)).isEqualTo(classId);
        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM qa_chunk WHERE source = ?", Long.class, "doc:" + documentId)).isPositive();
    }

    @Test
    void outsiderCourseScopedUploadReturnsBusinessForbiddenWithoutWritingRows() throws Exception {
        MockMultipartFile file = textFile("outsider-notes.txt", "不应写入课程范围的私有文档。");
        TokenService.TokenPair tokens = tokens(outsiderId, "STUDENT");

        mockMvc.perform(multipart("/api/rag/doc/upload")
                .file(file)
                .param("courseId", String.valueOf(courseId))
                .param("visibility", "private")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.accessToken()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));

        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM document WHERE user_id = ?", Long.class, outsiderId)).isZero();
    }

    @Test
    void refreshTokenCannotReachMultipartUpload() throws Exception {
        MockMultipartFile file = textFile("refresh-token.txt", "refresh token must not upload");
        TokenService.TokenPair tokens = tokens(enrolledStudentId, "STUDENT");

        mockMvc.perform(multipart("/api/rag/doc/upload")
                .file(file)
                .param("courseId", String.valueOf(courseId))
                .param("visibility", "private")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.refreshToken()))
            .andExpect(status().isUnauthorized());

        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM document WHERE user_id = ?", Long.class, enrolledStudentId)).isZero();
    }

    private MockMultipartFile textFile(String name, String content) {
        return new MockMultipartFile("file", name, "text/plain", content.getBytes(StandardCharsets.UTF_8));
    }

    private TokenService.TokenPair tokens(long userId, String role) {
        User user = new User();
        user.setId(userId);
        user.setRole(role);
        return tokenService.generateTokenPair(user);
    }

    private long insertUser(String username, String role) {
        return jdbc.queryForObject("""
            INSERT INTO users (email, username, role, nickname, created_at)
            VALUES (?, ?, ?, ?, now())
            RETURNING id
            """, Long.class, username + "@example.test", username, role, username);
    }
}
