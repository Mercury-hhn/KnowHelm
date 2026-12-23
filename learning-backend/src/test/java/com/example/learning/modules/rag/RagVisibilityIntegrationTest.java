package com.example.learning.modules.rag;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.rag.model.KnowledgeAssetView;
import com.example.learning.modules.rag.model.RagChunk;
import com.example.learning.modules.rag.service.KnowledgeAssetService;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@TestPropertySource(properties = "rag.mock=false")
public class RagVisibilityIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private RagService ragService;

    @Autowired
    private RagEmbeddingSupport embeddingSupport;

    @Autowired
    private DocumentRagService documentRagService;

    @Autowired
    private KnowledgeAssetService knowledgeAssetService;

    @Autowired
    @Qualifier("pgJdbcTemplate")
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private EmbeddingModel embeddingModel;

    @BeforeEach
    void ensurePgVectorSchema() throws Exception {
        when(embeddingModel.embed(anyList())).thenAnswer(invocation -> {
            List<?> texts = invocation.getArgument(0);
            List<float[]> embeddings = new ArrayList<>(texts.size());
            for (int i = 0; i < texts.size(); i++) {
                float[] vector = new float[1536];
                float base = (i + 1) / 1000f;
                for (int j = 0; j < vector.length; j++) {
                    vector[j] = base;
                }
                embeddings.add(vector);
            }
            return embeddings;
        });

        try (Connection connection = jdbcTemplate.getDataSource().getConnection()) {
            String product = connection.getMetaData().getDatabaseProductName();
            Assumptions.assumeTrue(product != null && product.toLowerCase().contains("postgres"));
        }

        // pgvector may not be installed/allowed in some environments.
        try {
            jdbcTemplate.execute("CREATE EXTENSION IF NOT EXISTS vector;");
        } catch (Exception ex) {
            Assumptions.assumeTrue(false, "pgvector extension unavailable: " + ex.getMessage());
        }

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS qa_chunk (
                id BIGSERIAL PRIMARY KEY,
                source VARCHAR(64) NOT NULL,
                owner_id BIGINT,
                course_id BIGINT,
                class_id BIGINT,
                visibility VARCHAR(32) DEFAULT 'course',
                content TEXT NOT NULL,
                embedding VECTOR(1536) NOT NULL,
                meta JSONB,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """);

        jdbcTemplate.execute("""
            CREATE TABLE IF NOT EXISTS document (
                id BIGSERIAL PRIMARY KEY,
                user_id BIGINT,
                course_id BIGINT,
                class_id BIGINT,
                visibility VARCHAR(32) DEFAULT 'course',
                file_name TEXT,
                file_type VARCHAR(16),
                file_url TEXT,
                file_path TEXT,
                status VARCHAR(16) DEFAULT 'PENDING',
                chunk_count INT DEFAULT 0,
                upload_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """);

        jdbcTemplate.execute("ALTER TABLE document ADD COLUMN IF NOT EXISTS visibility VARCHAR(32) DEFAULT 'course';");
        seedSyntheticReferences();
    }

    @AfterEach
    void cleanupSyntheticReferences() {
        jdbcTemplate.update("DELETE FROM qa_chunk WHERE owner_id IN (1001, 1002, 2001, 2003, 3001) OR course_id IN (99991, 99992, 99993, 99994)");
        jdbcTemplate.update("DELETE FROM document WHERE user_id IN (1001, 1002, 2001, 2003, 3001) OR course_id IN (99991, 99992, 99993, 99994)");
        jdbcTemplate.update("DELETE FROM course WHERE id IN (99991, 99992, 99993, 99994)");
        jdbcTemplate.update("DELETE FROM users WHERE id IN (1001, 1002, 2001, 2003, 3001)");
    }

    @Test
    void studentCourseSearchHidesOthersPrivateChunks() {
        long courseId = 99991L;
        long studentId = 1001L;
        long otherStudentId = 1002L;
        long teacherId = 2001L;

        String sourcePrefix = "test-vis:" + System.currentTimeMillis() + ":";
        String courseContent = "course-visible-content";
        String myPrivateContent = "my-private-content";
        String otherPrivateContent = "other-private-content";

        try {
            insertChunk(sourcePrefix + "course", teacherId, courseId, "course", courseContent);
            insertChunk(sourcePrefix + "private-mine", studentId, courseId, "private", myPrivateContent);
            insertChunk(sourcePrefix + "private-other", otherStudentId, courseId, "private", otherPrivateContent);

            List<RagChunk> results = ragService.searchCourseVisibleForStudent(myPrivateContent, courseId, studentId, 10);
            List<String> contents = results.stream().map(RagChunk::content).toList();

            assertTrue(contents.contains(courseContent));
            assertTrue(contents.contains(myPrivateContent));
            assertTrue(!contents.contains(otherPrivateContent));
        } finally {
            jdbcTemplate.update("DELETE FROM qa_chunk WHERE source LIKE ?", sourcePrefix + "%");
        }
    }

    @Test
    void teacherOwnerOnlySearchHidesOwnerlessForeignCourseChunks() {
        long teacherId = 2001L;
        long ownedCourseId = 99991L;
        long foreignCourseId = 99992L;

        String sourcePrefix = "test-teacher-owner-only:" + System.currentTimeMillis() + ":";
        String ownedContent = "teacher-owned-owner-only-content";
        String ownerlessForeignContent = "ownerless-foreign-course-content";

        try {
            insertChunk(sourcePrefix + "owned", teacherId, ownedCourseId, "course", ownedContent);
            insertChunk(sourcePrefix + "ownerless-foreign", null, foreignCourseId, "course", ownerlessForeignContent);

            List<RagChunk> results = ragService.searchOwnedOnly("content", null, null, teacherId, 10);
            List<String> contents = results.stream().map(RagChunk::content).toList();

            assertTrue(contents.contains(ownedContent));
            assertFalse(contents.contains(ownerlessForeignContent));
        } finally {
            jdbcTemplate.update("DELETE FROM qa_chunk WHERE source LIKE ?", sourcePrefix + "%");
        }
    }

    @Test
    void teacherScopedSearchCanIncludeOwnerlessChunkInsideExplicitScope() {
        long teacherId = 2001L;
        long courseId = 99991L;

        String sourcePrefix = "test-teacher-scoped-shared:" + System.currentTimeMillis() + ":";
        String ownerlessScopedContent = "ownerless-scoped-course-content";

        try {
            insertChunk(sourcePrefix + "ownerless-scoped", null, courseId, "course", ownerlessScopedContent);

            List<RagChunk> results = ragService.search("ownerless", courseId, null, teacherId, 10);
            List<String> contents = results.stream().map(RagChunk::content).toList();

            assertTrue(contents.contains(ownerlessScopedContent));
        } finally {
            jdbcTemplate.update("DELETE FROM qa_chunk WHERE source LIKE ?", sourcePrefix + "%");
        }
    }

    @Test
    void noUserSearchWithoutPrivateHidesForeignPrivateChunks() {
        long courseId = 99991L;
        long studentId = 1001L;
        long otherStudentId = 1002L;

        String sourcePrefix = "test-no-user-private:" + System.currentTimeMillis() + ":";
        String courseContent = "no-user-course-visible-content";
        String privateContent = "no-user-foreign-private-content";

        try {
            insertChunk(sourcePrefix + "course", studentId, courseId, "course", courseContent);
            insertChunk(sourcePrefix + "private-other", otherStudentId, courseId, "private", privateContent);

            List<RagChunk> results = ragService.searchWithoutPrivate("content", courseId, null, 10);
            List<String> contents = results.stream().map(RagChunk::content).toList();

            assertTrue(contents.contains(courseContent));
            assertFalse(contents.contains(privateContent));
        } finally {
            jdbcTemplate.update("DELETE FROM qa_chunk WHERE source LIKE ?", sourcePrefix + "%");
        }
    }

    @Test
    void deleteDocumentPurgesQaChunks() {
        long ownerId = 3001L;
        long courseId = 99992L;

        Long docId = jdbcTemplate.queryForObject("""
            INSERT INTO document (user_id, course_id, visibility, file_name, file_type, file_url, file_path, status, chunk_count, upload_time)
            VALUES (?, ?, 'private', 'x.txt', 'txt', '/files/x.txt', '2026-01-01/x.txt', 'READY', 1, now())
            RETURNING id
            """, new Object[]{ownerId, courseId}, Long.class);
        Assumptions.assumeTrue(docId != null);

        String source = "doc:" + docId;
        try {
            insertChunk(source, ownerId, courseId, "private", "doc-private-content");

            int deleted = documentRagService.deleteDocument(docId, ownerId, false);
            assertEquals(1, deleted);

            Long remainingChunks = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM qa_chunk WHERE source = ?", new Object[]{source}, Long.class);
            Long remainingDocs = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM document WHERE id = ?", new Object[]{docId}, Long.class);
            assertEquals(0L, remainingChunks == null ? 0L : remainingChunks);
            assertEquals(0L, remainingDocs == null ? 0L : remainingDocs);
        } finally {
            jdbcTemplate.update("DELETE FROM qa_chunk WHERE source = ?", source);
            jdbcTemplate.update("DELETE FROM document WHERE id = ?", docId);
        }
    }

    @Test
    void upsertChunksReplacesExistingChunksWithinSameScope() {
        long ownerId = 2003L;
        long courseId = 99993L;
        String source = "test-upsert:" + System.currentTimeMillis();

        try {
            ragService.upsertChunks(source, ownerId, courseId, null, "course",
                List.of("first content", "second content"));
            ragService.upsertChunks(source, ownerId, courseId, null, "course",
                List.of("replacement content"));

            Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM qa_chunk
                WHERE source = ? AND owner_id = ? AND course_id = ? AND visibility = 'course'
                """, Long.class, source, ownerId, courseId);
            List<String> contents = jdbcTemplate.query("""
                SELECT content FROM qa_chunk
                WHERE source = ? AND owner_id = ? AND course_id = ? AND visibility = 'course'
                ORDER BY id
                """, (rs, rowNum) -> rs.getString("content"), source, ownerId, courseId);

            assertEquals(1L, count == null ? 0L : count);
            assertEquals(List.of("replacement content"), contents);
        } finally {
            jdbcTemplate.update("DELETE FROM qa_chunk WHERE source = ?", source);
        }
    }

    @Test
    void searchFallsBackToKeywordWhenEmbeddingProviderUnavailable() {
        long courseId = 99994L;
        long studentId = 1001L;
        long teacherId = 2001L;
        String sourcePrefix = "test-fallback:" + System.currentTimeMillis() + ":";
        String keywordContent = "监督学习依赖标签数据并关注泛化能力";

        try {
            insertChunk(sourcePrefix + "course", teacherId, courseId, "course", keywordContent);
            when(embeddingModel.embed(anyList())).thenThrow(new RuntimeException("embedding provider down"));

            List<RagChunk> results = ragService.searchCourseVisibleForStudent("监督学习", courseId, studentId, 5);
            List<String> contents = results.stream().map(RagChunk::content).toList();

            assertTrue(contents.contains(keywordContent));
        } finally {
            jdbcTemplate.update("DELETE FROM qa_chunk WHERE source LIKE ?", sourcePrefix + "%");
        }
    }

    @Test
    void resourceTranscriptIsIndexedAsKnowledgeAsset() {
        long suffix = System.currentTimeMillis();
        Long teacherId = jdbcTemplate.queryForObject("""
            INSERT INTO users (email, username, password_hash, role, nickname, created_at)
            VALUES (?, ?, 'noop', 'TEACHER', 'Teacher', now())
            RETURNING id
            """, Long.class, "teacher" + suffix + "@example.com", "teacher_" + suffix);
        Assumptions.assumeTrue(teacherId != null);

        Long courseId = jdbcTemplate.queryForObject("""
            INSERT INTO course (title, description, teacher_id, status, created_at)
            VALUES (?, 'course for transcript indexing', ?, 1, now())
            RETURNING id
            """, Long.class, "Transcript Course " + suffix, teacherId);
        Assumptions.assumeTrue(courseId != null);

        Long resourceId = jdbcTemplate.queryForObject("""
            INSERT INTO resource (course_id, type, url, size, created_at)
            VALUES (?, 'VIDEO', ?, 1024, now())
            RETURNING id
            """, Long.class, courseId, "/files/mock-video-" + suffix + ".mp4");
        Assumptions.assumeTrue(resourceId != null);

        try {
            var result = knowledgeAssetService.ingestResourceTranscript(
                resourceId,
                teacherId,
                "视频字幕",
                "人工智能系统需要数据、模型和评估指标。监督学习依赖标签数据。"
            );

            assertEquals("READY", result.status());

            Long assetCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM knowledge_asset WHERE resource_id = ? AND asset_kind = ?",
                Long.class,
                resourceId,
                KnowledgeAssetService.KIND_RESOURCE_TRANSCRIPT
            );
            Long chunkCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM qa_chunk WHERE source = ?",
                Long.class,
                "asset:" + result.id()
            );

            assertEquals(1L, assetCount == null ? 0L : assetCount);
            assertTrue((chunkCount == null ? 0L : chunkCount) > 0);
        } finally {
            jdbcTemplate.update("DELETE FROM qa_chunk WHERE source LIKE 'asset:%'");
            jdbcTemplate.update("DELETE FROM knowledge_asset WHERE resource_id = ?", resourceId);
            jdbcTemplate.update("DELETE FROM resource WHERE id = ?", resourceId);
            jdbcTemplate.update("DELETE FROM course WHERE id = ?", courseId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", teacherId);
        }
    }

    @Test
    void teacherAssetListWithoutFiltersOnlyReturnsOwnedScopes() {
        long suffix = System.currentTimeMillis();
        Long teacherId = insertUser("asset_teacher_" + suffix);
        Long otherTeacherId = insertUser("asset_other_teacher_" + suffix);
        Long courseId = insertCourse("Asset Course " + suffix, teacherId);
        Long otherCourseId = insertCourse("Other Asset Course " + suffix, otherTeacherId);
        Long resourceId = insertResource(courseId, suffix);
        Long otherResourceId = insertResource(otherCourseId, suffix + 1);
        Long classId = insertClassroom("Asset Class " + suffix, teacherId);
        Long otherClassId = insertClassroom("Other Asset Class " + suffix, otherTeacherId);
        Long ownedPodcastId = insertPodcast(teacherId, courseId, "Owned Podcast " + suffix);
        Long otherPodcastId = insertPodcast(otherTeacherId, otherCourseId, "Other Podcast " + suffix);

        List<Long> assetIds = new ArrayList<>();
        try {
            Long courseAssetId = insertKnowledgeAsset(teacherId, courseId, null, null, null, "course preview visible");
            Long resourceAssetId = insertKnowledgeAsset(otherTeacherId, null, null, resourceId, null, "resource preview visible");
            Long classAssetId = insertKnowledgeAsset(otherTeacherId, null, classId, null, null, "class preview visible");
            Long podcastAssetId = insertKnowledgeAsset(otherTeacherId, null, null, null, ownedPodcastId, "podcast preview visible");
            Long selfAssetId = insertKnowledgeAsset(teacherId, null, null, null, null, "self preview visible");
            Long otherAssetId = insertKnowledgeAsset(otherTeacherId, otherCourseId, otherClassId, otherResourceId, otherPodcastId, "other preview forbidden");
            Long conflictingAssetId = insertKnowledgeAsset(otherTeacherId, courseId, null, otherResourceId, null, "conflicting relation forbidden");
            Long selfConflictingAssetId = insertKnowledgeAsset(teacherId, otherCourseId, null, otherResourceId, null, "self conflicting relation visible");
            assetIds.addAll(List.of(courseAssetId, resourceAssetId, classAssetId, podcastAssetId, selfAssetId,
                otherAssetId, conflictingAssetId, selfConflictingAssetId));

            List<KnowledgeAssetView> views = knowledgeAssetService.listAssets(null, null, null, null, teacherId, false);
            List<Long> visibleIds = views.stream().map(KnowledgeAssetView::id).toList();
            List<String> previews = views.stream().map(KnowledgeAssetView::textPreview).toList();

            assertTrue(visibleIds.contains(courseAssetId));
            assertTrue(visibleIds.contains(resourceAssetId));
            assertTrue(visibleIds.contains(classAssetId));
            assertFalse(visibleIds.contains(podcastAssetId));
            assertTrue(visibleIds.contains(selfAssetId));
            assertTrue(visibleIds.contains(selfConflictingAssetId));
            assertFalse(visibleIds.contains(otherAssetId));
            assertFalse(visibleIds.contains(conflictingAssetId));
            assertFalse(previews.stream().anyMatch(preview -> preview.contains("other preview forbidden")));
            assertFalse(previews.stream().anyMatch(preview -> preview.contains("conflicting relation forbidden")));
        } finally {
            cleanupKnowledgeAssetScenario(assetIds, List.of(resourceId, otherResourceId), List.of(ownedPodcastId, otherPodcastId),
                List.of(courseId, otherCourseId), List.of(classId, otherClassId), List.of(teacherId, otherTeacherId));
        }
    }

    @Test
    void teacherCannotExtractOtherTeacherKnowledgeAssetByAssetId() {
        long suffix = System.currentTimeMillis();
        Long teacherId = insertUser("asset_extract_teacher_" + suffix);
        Long otherTeacherId = insertUser("asset_extract_other_teacher_" + suffix);
        Long otherCourseId = insertCourse("Other Extract Course " + suffix, otherTeacherId);
        List<Long> assetIds = new ArrayList<>();
        try {
            Long otherAssetId = insertKnowledgeAsset(otherTeacherId, otherCourseId, null, null, null, "other extract forbidden");
            assetIds.add(otherAssetId);

            BizException ex = assertThrows(BizException.class,
                () -> knowledgeAssetService.loadAuthorizedAssetText(otherAssetId, null, teacherId, false));

            assertEquals(403, ex.getCode());
        } finally {
            cleanupKnowledgeAssetScenario(assetIds, List.of(), List.of(), List.of(otherCourseId), List.of(), List.of(teacherId, otherTeacherId));
        }
    }

    @Test
    void extractKnowledgeAssetRejectsForgedCourseIdMismatch() {
        long suffix = System.currentTimeMillis();
        Long teacherId = insertUser("asset_extract_course_teacher_" + suffix);
        Long courseId = insertCourse("Extract Course " + suffix, teacherId);
        Long otherCourseId = insertCourse("Extract Other Course " + suffix, teacherId);
        List<Long> assetIds = new ArrayList<>();
        try {
            Long assetId = insertKnowledgeAsset(teacherId, courseId, null, null, null, "owned extract text");
            assetIds.add(assetId);

            BizException ex = assertThrows(BizException.class,
                () -> knowledgeAssetService.loadAuthorizedAssetText(assetId, otherCourseId, teacherId, false));
            KnowledgeAssetService.ExtractableAssetText text =
                knowledgeAssetService.loadAuthorizedAssetText(assetId, null, teacherId, false);

            assertEquals(403, ex.getCode());
            assertEquals(courseId, text.courseId());
            assertEquals("owned extract text", text.text());
        } finally {
            cleanupKnowledgeAssetScenario(assetIds, List.of(), List.of(), List.of(courseId, otherCourseId), List.of(), List.of(teacherId));
        }
    }

    @Test
    void teacherCannotForgeOwnerFilterForKnowledgeAssets() {
        long suffix = System.currentTimeMillis();
        Long teacherId = insertUser("asset_owner_teacher_" + suffix);
        Long otherTeacherId = insertUser("asset_owner_other_teacher_" + suffix);
        try {
            BizException ex = assertThrows(BizException.class,
                () -> knowledgeAssetService.listAssets(null, null, null, otherTeacherId, teacherId, false));
            assertEquals(403, ex.getCode());
        } finally {
            jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?)", teacherId, otherTeacherId);
        }
    }

    @Test
    void teacherCannotUseOtherTeacherResourceOrPodcastFilters() {
        long suffix = System.currentTimeMillis();
        Long teacherId = insertUser("asset_filter_teacher_" + suffix);
        Long otherTeacherId = insertUser("asset_filter_other_teacher_" + suffix);
        Long otherCourseId = insertCourse("Other Filter Course " + suffix, otherTeacherId);
        Long otherResourceId = insertResource(otherCourseId, suffix);
        Long otherPodcastId = insertPodcast(otherTeacherId, otherCourseId, "Other Filter Podcast " + suffix);
        try {
            BizException resourceEx = assertThrows(BizException.class,
                () -> knowledgeAssetService.listAssets(null, otherResourceId, null, null, teacherId, false));
            BizException podcastEx = assertThrows(BizException.class,
                () -> knowledgeAssetService.listAssets(null, null, otherPodcastId, null, teacherId, false));

            assertEquals(403, resourceEx.getCode());
            assertEquals(403, podcastEx.getCode());
        } finally {
            cleanupKnowledgeAssetScenario(List.of(), List.of(otherResourceId), List.of(otherPodcastId),
                List.of(otherCourseId), List.of(), List.of(teacherId, otherTeacherId));
        }
    }

    @Test
    void adminAssetListKeepsGlobalScope() {
        long suffix = System.currentTimeMillis();
        Long teacherId = insertUser("asset_admin_teacher_" + suffix);
        Long otherTeacherId = insertUser("asset_admin_other_teacher_" + suffix);
        Long courseId = insertCourse("Admin Asset Course " + suffix, teacherId);
        Long otherCourseId = insertCourse("Admin Other Asset Course " + suffix, otherTeacherId);
        List<Long> assetIds = new ArrayList<>();
        try {
            Long assetId = insertKnowledgeAsset(teacherId, courseId, null, null, null, "admin can see one");
            Long otherAssetId = insertKnowledgeAsset(otherTeacherId, otherCourseId, null, null, null, "admin can see other");
            assetIds.addAll(List.of(assetId, otherAssetId));

            List<Long> visibleIds = knowledgeAssetService.listAssets(null, null, null, null, teacherId, true)
                .stream()
                .map(KnowledgeAssetView::id)
                .toList();

            assertTrue(visibleIds.contains(assetId));
            assertTrue(visibleIds.contains(otherAssetId));
        } finally {
            cleanupKnowledgeAssetScenario(assetIds, List.of(), List.of(), List.of(courseId, otherCourseId), List.of(), List.of(teacherId, otherTeacherId));
        }
    }

    private void insertChunk(String source, Long ownerId, long courseId, String visibility, String content) {
        var vec = embeddingSupport.generateEmbeddings(List.of(content)).get(0);
        jdbcTemplate.update("""
            INSERT INTO qa_chunk (source, owner_id, course_id, class_id, visibility, content, embedding, meta, created_at, updated_at)
            VALUES (?, ?, ?, NULL, ?, ?, ?::vector, '{}'::jsonb, now(), now())
            """,
            source,
            ownerId,
            courseId,
            visibility,
            content,
            embeddingSupport.toPgVector(vec)
        );
    }

    private void seedSyntheticReferences() {
        jdbcTemplate.update("""
            INSERT INTO users (id, username, password_hash, role, nickname, created_at)
            VALUES
                (1001, 'rag_student_1001', 'noop', 'STUDENT', 'RAG Student 1001', now()),
                (1002, 'rag_student_1002', 'noop', 'STUDENT', 'RAG Student 1002', now()),
                (2001, 'rag_teacher_2001', 'noop', 'TEACHER', 'RAG Teacher 2001', now()),
                (2003, 'rag_teacher_2003', 'noop', 'TEACHER', 'RAG Teacher 2003', now()),
                (3001, 'rag_owner_3001', 'noop', 'TEACHER', 'RAG Owner 3001', now())
            ON CONFLICT (id) DO NOTHING
            """);
        jdbcTemplate.update("""
            INSERT INTO course (id, title, description, teacher_id, status, created_at)
            VALUES
                (99991, 'RAG Visibility Course 99991', 'synthetic course', 2001, 1, now()),
                (99992, 'RAG Visibility Course 99992', 'synthetic course', 3001, 1, now()),
                (99993, 'RAG Visibility Course 99993', 'synthetic course', 2003, 1, now()),
                (99994, 'RAG Visibility Course 99994', 'synthetic course', 2001, 1, now())
            ON CONFLICT (id) DO NOTHING
            """);
    }

    private Long insertUser(String username) {
        Long id = jdbcTemplate.queryForObject("""
            INSERT INTO users (email, username, password_hash, role, nickname, created_at)
            VALUES (?, ?, 'noop', 'TEACHER', ?, now())
            RETURNING id
            """, Long.class, username + "@example.com", username, username);
        Assumptions.assumeTrue(id != null);
        return id;
    }

    private Long insertCourse(String title, Long teacherId) {
        Long id = jdbcTemplate.queryForObject("""
            INSERT INTO course (title, description, teacher_id, status, created_at)
            VALUES (?, 'knowledge asset auth test', ?, 1, now())
            RETURNING id
            """, Long.class, title, teacherId);
        Assumptions.assumeTrue(id != null);
        return id;
    }

    private Long insertResource(Long courseId, long suffix) {
        Long id = jdbcTemplate.queryForObject("""
            INSERT INTO resource (course_id, type, url, size, created_at)
            VALUES (?, 'DOC', ?, 1024, now())
            RETURNING id
            """, Long.class, courseId, "/files/knowledge-asset-auth-" + suffix + ".pdf");
        Assumptions.assumeTrue(id != null);
        return id;
    }

    private Long insertClassroom(String name, Long teacherId) {
        Long id = jdbcTemplate.queryForObject("""
            INSERT INTO classroom (name, code, description, teacher_id, created_at)
            VALUES (?, ?, 'knowledge asset auth test', ?, now())
            RETURNING id
            """, Long.class, name, "KA" + Math.abs(name.hashCode()), teacherId);
        Assumptions.assumeTrue(id != null);
        return id;
    }

    private Long insertPodcast(Long userId, Long courseId, String title) {
        Long id = jdbcTemplate.queryForObject("""
            INSERT INTO podcast (user_id, course_id, title, script, status, created_at)
            VALUES (?, ?, ?, 'podcast script', 'script_only', now())
            RETURNING id
            """, Long.class, userId, courseId, title);
        Assumptions.assumeTrue(id != null);
        return id;
    }

    private Long insertKnowledgeAsset(Long ownerId,
                                      Long courseId,
                                      Long classId,
                                      Long resourceId,
                                      Long podcastId,
                                      String textContent) {
        Long id = jdbcTemplate.queryForObject("""
            INSERT INTO knowledge_asset (
                owner_id, course_id, class_id, resource_id, podcast_id, asset_kind, title,
                content_type, source_url, text_content, visibility, status, chunk_count, created_at, updated_at
            )
            VALUES (?, ?, ?, ?, ?, 'TEST_ASSET', 'Knowledge Asset Auth Test',
                'text/plain', 'test://knowledge-asset-auth', ?, 'course', 'READY', 1, now(), now())
            RETURNING id
            """, Long.class, ownerId, courseId, classId, resourceId, podcastId, textContent);
        Assumptions.assumeTrue(id != null);
        return id;
    }

    private void cleanupKnowledgeAssetScenario(List<Long> assetIds,
                                               List<Long> resourceIds,
                                               List<Long> podcastIds,
                                               List<Long> courseIds,
                                               List<Long> classIds,
                                               List<Long> userIds) {
        for (Long assetId : assetIds) {
            jdbcTemplate.update("DELETE FROM knowledge_asset WHERE id = ?", assetId);
        }
        for (Long podcastId : podcastIds) {
            jdbcTemplate.update("DELETE FROM podcast WHERE id = ?", podcastId);
        }
        for (Long resourceId : resourceIds) {
            jdbcTemplate.update("DELETE FROM resource WHERE id = ?", resourceId);
        }
        for (Long classId : classIds) {
            jdbcTemplate.update("DELETE FROM classroom WHERE id = ?", classId);
        }
        for (Long courseId : courseIds) {
            jdbcTemplate.update("DELETE FROM course WHERE id = ?", courseId);
        }
        for (Long userId : userIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }
}
