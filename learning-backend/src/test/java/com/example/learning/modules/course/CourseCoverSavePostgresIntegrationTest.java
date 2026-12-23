package com.example.learning.modules.course;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.service.CourseCoverService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.security.TokenService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CourseCoverSavePostgresIntegrationTest extends AbstractIntegrationTest {
    private static final Path ROOT = temporaryRoot();
    @DynamicPropertySource
    static void storageProperties(DynamicPropertyRegistry registry) {
        registry.add("storage.local-path", ROOT::toString);
    }
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TokenService tokenService;
    @Autowired private CourseCoverService coverService;
    @Autowired private FileStorageService storage;
    @Autowired private PlatformTransactionManager transactionManager;
    private long teacherId;
    private long outsiderId;
    private long studentId;

    @BeforeEach
    void fixture() {
        String prefix = "cover_save_" + UUID.randomUUID();
        teacherId = user(prefix + "_teacher", "TEACHER");
        outsiderId = user(prefix + "_outsider", "TEACHER");
        studentId = user(prefix + "_student", "STUDENT");
    }
    @AfterEach
    void cleanup() throws Exception {
        jdbc.update("DELETE FROM course WHERE teacher_id IN (?, ?)", teacherId, outsiderId);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", teacherId, outsiderId, studentId);
        try (var files = Files.walk(ROOT)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                if (!path.equals(ROOT)) Files.deleteIfExists(path);
            }
        }
    }

    @Test
    void jwtMultipartCreateAndUpdateBindCoverAndAuthorizeOnlyCourseReaders() throws Exception {
        Course payload = new Course();
        payload.setTitle("封面课程");
        payload.setTags("计算机科学");
        var result = mockMvc.perform(multipart("/api/courses/with-cover")
                .file(image()).file(coursePart(payload))
                .header("Authorization", bearer(teacherId, "TEACHER")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0)).andReturn();
        var saved = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        long id = saved.path("id").asLong();
        String url = saved.path("cover").asText();
        assertThat(jdbc.queryForObject("SELECT tags FROM course WHERE id=?", String.class, id))
            .isEqualTo("计算机科学");
        assertThat(fileCount()).isEqualTo(4);
        jdbc.update("INSERT INTO enroll(user_id,course_id) VALUES (?,?)", studentId, id);
        for (String coverUrl : family(url)) {
            mockMvc.perform(get(coverUrl).header("Authorization", bearer(teacherId, "TEACHER")))
                .andExpect(status().isOk());
            mockMvc.perform(get(coverUrl).header("Authorization", bearer(studentId, "STUDENT")))
                .andExpect(status().isOk());
            mockMvc.perform(get(coverUrl).header("Authorization", bearer(outsiderId, "TEACHER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(403));
        }
        payload.setId(id);
        mockMvc.perform(multipart("/api/courses/with-cover").file(image()).file(coursePart(payload))
                .with(request -> { request.setMethod("PUT"); return request; })
                .header("Authorization", bearer(outsiderId, "TEACHER")))
            .andExpect(jsonPath("$.code").value(403));
        assertThat(fileCount()).isEqualTo(4);
        mockMvc.perform(multipart("/api/courses/with-cover").file(image()).file(coursePart(payload))
                .header("Authorization", bearer(studentId, "STUDENT")))
            .andExpect(status().isForbidden());
        payload.setTitle("更新后的课程");
        mockMvc.perform(multipart("/api/courses/with-cover").file(image()).file(coursePart(payload))
                .with(request -> { request.setMethod("PUT"); return request; })
                .header("Authorization", bearer(teacherId, "TEACHER")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.data.title").value("更新后的课程"));
        assertThat(jdbc.queryForObject("SELECT cover FROM course WHERE id=?", String.class, id)).isNotEqualTo(url);
        for (String old : family(url)) {
            assertThat(Files.exists(ROOT.resolve(storage.resolveRelativePathFromUrl(old)))).isFalse();
        }
        assertThat(fileCount()).isEqualTo(4);
    }

    @Test
    void transactionRollbackRetainsOldCoverAndReclaimsOnlyNewImageFamily() throws Exception {
        Course course = new Course();
        course.setTitle("Original title");
        Course saved = coverService.save(course, image(), teacherId, false);
        String original = saved.getCover();
        Course update = new Course();
        update.setId(saved.getId());
        update.setTitle("Rolled back title");
        assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            coverService.save(update, image(), teacherId, false);
            throw new IllegalStateException("Force outer transaction rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT cover FROM course WHERE id=?", String.class, saved.getId()))
            .isEqualTo(original);
        assertThat(jdbc.queryForObject("SELECT title FROM course WHERE id=?", String.class, saved.getId()))
            .isEqualTo("Original title");
        assertThat(fileCount()).isEqualTo(4);
        for (String url : family(original)) {
            assertThat(Files.exists(ROOT.resolve(storage.resolveRelativePathFromUrl(url)))).isTrue();
        }
    }

    private MockMultipartFile coursePart(Course payload) throws Exception {
        return new MockMultipartFile("course", "course.json", "application/json", objectMapper.writeValueAsBytes(payload));
    }
    private MockMultipartFile image() {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(80, 60, BufferedImage.TYPE_INT_RGB), "png", bytes);
            return new MockMultipartFile("file", "cover.png", "image/png", bytes.toByteArray());
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private List<String> family(String url) {
        int dot = url.lastIndexOf('.');
        String base = url.substring(0, dot);
        return List.of(url, base + "_16x9.png", base + "_4x3.png", base + "_1x1.png");
    }
    private long fileCount() throws Exception {
        try (var paths = Files.walk(ROOT)) { return paths.filter(Files::isRegularFile).count(); }
    }
    private long user(String username, String role) {
        return jdbc.queryForObject("INSERT INTO users(username,role,created_at) VALUES (?,?,now()) RETURNING id",
            Long.class, username, role);
    }
    private String bearer(long userId, String role) {
        User user = new User(); user.setId(userId); user.setRole(role);
        return "Bearer " + tokenService.generateTokenPair(user).accessToken();
    }
    private static Path temporaryRoot() {
        try { return Files.createTempDirectory("course-cover-save-"); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}
