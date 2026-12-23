package com.example.learning.modules.rag;

import com.example.learning.ai.AiModelInvoker;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.AdminController;
import com.example.learning.modules.admin.service.AdminReadinessService;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.unit.DataSize;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RagCheckpointAndReadinessTest {

    private JdbcTemplate jdbc;
    private RagEmbeddingSupport embedding;
    private DocumentParseSubService parser;
    private FileStorageService storage;
    private DocumentRagService service;

    @BeforeEach
    void setup() {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:m3rag_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        JdbcTemplate realJdbc = new JdbcTemplate(ds);
        jdbc = spy(realJdbc);
        jdbc.execute("""
            CREATE TABLE document (
                id BIGINT PRIMARY KEY,
                user_id BIGINT,
                course_id BIGINT,
                class_id BIGINT,
                visibility VARCHAR(20),
                file_name VARCHAR(255),
                file_type VARCHAR(64),
                file_url VARCHAR(500),
                file_path VARCHAR(500),
                status VARCHAR(32),
                chunk_count INT,
                upload_time TIMESTAMP,
                embedding_model VARCHAR(128),
                embedding_dim INT,
                index_version INT DEFAULT 1,
                last_indexed_chunk_index INT DEFAULT -1,
                index_status VARCHAR(24),
                index_error TEXT
            )
            """);
        jdbc.execute("""
            CREATE TABLE qa_chunk (
                id BIGINT AUTO_INCREMENT PRIMARY KEY,
                source VARCHAR(128),
                owner_id BIGINT,
                course_id BIGINT,
                class_id BIGINT,
                visibility VARCHAR(20),
                content TEXT,
                embedding VARCHAR(200),
                meta VARCHAR(1000),
                created_at TIMESTAMP,
                updated_at TIMESTAMP
            )
            """);
        jdbc.execute("""
            CREATE TABLE rag_index_job (
                id BIGINT AUTO_INCREMENT PRIMARY KEY,
                document_id BIGINT,
                trigger_user_id BIGINT,
                job_type VARCHAR(24),
                status VARCHAR(24),
                total_chunks INT,
                succeeded_chunks INT,
                failed_chunks INT,
                start_chunk_index INT,
                last_chunk_index INT,
                error_message TEXT,
                duration_ms BIGINT,
                created_at TIMESTAMP,
                finished_at TIMESTAMP
            )
            """);

        embedding = mock(RagEmbeddingSupport.class);
        when(embedding.getEmbeddingModelName()).thenReturn("text-embedding-v4");
        when(embedding.getEmbeddingDim()).thenReturn(1536);
        when(embedding.toPgVector(anyList())).thenReturn("[1.0]");
        when(embedding.toJson(anyMap())).thenReturn("{}");

        parser = mock(DocumentParseSubService.class);
        storage = mock(FileStorageService.class);
        doAnswer(inv -> {
            BatchPreparedStatementSetter pss = inv.getArgument(1);
            int n = pss.getBatchSize();
            int[] counts = new int[n];
            for (int i = 0; i < n; i++) {
                jdbc.update("INSERT INTO qa_chunk (source, content) VALUES ('doc:1', ?)", "chunk-inserted-" + i);
                counts[i] = 1;
            }
            return counts;
        }).when(jdbc).batchUpdate(startsWith("INSERT INTO qa_chunk"), any(BatchPreparedStatementSetter.class));
        service = new DocumentRagService(
            jdbc, embedding, parser, storage, DataSize.ofMegabytes(20),
            mock(AdminSettingsService.class), new DataSourceTransactionManager(ds),
            mock(DocumentFileCleanupService.class));
    }

    @Test
    void resumeIndexOnlyComputesRemainingChunksAfterBatch2Failure() {
        jdbc.update("""
            INSERT INTO document (id, user_id, course_id, class_id, visibility, file_name, file_type, file_url, file_path, status, chunk_count, upload_time, index_version, last_indexed_chunk_index, index_status)
            VALUES (1, 7, 100, NULL, 'course', 'big.pdf', 'pdf', '/files/big.pdf', 'documents/big.pdf', 'PENDING', 0, CURRENT_TIMESTAMP, 1, -1, 'PENDING')
            """);
        when(storage.readStoredBytes("documents/big.pdf")).thenReturn("dummy".getBytes(StandardCharsets.UTF_8));
        when(parser.parseByType(eq("pdf"), any())).thenReturn(List.of(new DocumentParseSubService.PageText(1, "text")));

        List<DocumentParseSubService.ChunkPayload> twentyChunks = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            twentyChunks.add(new DocumentParseSubService.ChunkPayload(i + 1, 1, "chunk-" + i));
        }
        when(parser.buildChunks(anyList())).thenReturn(twentyChunks);

        AtomicInteger batchCall = new AtomicInteger(0);
        when(embedding.generateEmbeddings(anyList())).thenAnswer(inv -> {
            List<String> texts = inv.getArgument(0);
            int callNo = batchCall.incrementAndGet();
            if (callNo == 2) {
                throw new BizException(503, "UPSTREAM_RATE_LIMIT");
            }
            List<List<Double>> vecs = new ArrayList<>();
            for (int i = 0; i < texts.size(); i++) {
                vecs.add(List.of(0.5d));
            }
            return vecs;
        });

        assertThatThrownBy(() -> service.reindexDocument(1L, 7L, false))
            .isInstanceOf(BizException.class)
            .hasMessage("UPSTREAM_RATE_LIMIT");

        assertThat(jdbc.queryForObject("SELECT status FROM document WHERE id = 1", String.class)).isEqualTo("PARTIAL");
        assertThat(jdbc.queryForObject("SELECT last_indexed_chunk_index FROM document WHERE id = 1", Integer.class)).isEqualTo(15);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM qa_chunk WHERE source = 'doc:1'", Integer.class)).isEqualTo(16);

        // Resume: only remaining 4 chunks (index 16..19) should be sent to generateEmbeddings
        List<List<String>> resumedCalls = new ArrayList<>();
        when(embedding.generateEmbeddings(anyList())).thenAnswer(inv -> {
            List<String> texts = inv.getArgument(0);
            resumedCalls.add(List.copyOf(texts));
            List<List<Double>> vecs = new ArrayList<>();
            for (int i = 0; i < texts.size(); i++) {
                vecs.add(List.of(0.5d));
            }
            return vecs;
        });

        DocumentRagService.IngestResult resumed = service.resumeIndexDocument(1L, 7L, false);
        assertThat(resumed.status()).isEqualTo("READY");
        assertThat(resumed.chunkCount()).isEqualTo(20);
        assertThat(resumedCalls).hasSize(1);
        assertThat(resumedCalls.get(0)).containsExactly("chunk-16", "chunk-17", "chunk-18", "chunk-19");
        assertThat(jdbc.queryForObject("SELECT status FROM document WHERE id = 1", String.class)).isEqualTo("READY");
        assertThat(jdbc.queryForObject("SELECT last_indexed_chunk_index FROM document WHERE id = 1", Integer.class)).isEqualTo(19);
    }

    @Test
    void detectsStaleModelDriftWhenConfiguredEmbeddingModelChanges() {
        jdbc.update("""
            INSERT INTO document (id, user_id, course_id, class_id, visibility, file_name, file_type, file_url, file_path, status, chunk_count, upload_time, embedding_model, embedding_dim, index_version, last_indexed_chunk_index, index_status)
            VALUES (2, 7, 100, NULL, 'course', 'old.pdf', 'pdf', '/files/old.pdf', 'documents/old.pdf', 'READY', 5, CURRENT_TIMESTAMP, 'text-embedding-v2', 1536, 1, 4, 'READY')
            """);

        var docs = service.listDocuments(7L, 100L, true);
        assertThat(docs).hasSize(1);
        assertThat(docs.get(0).stale()).isTrue();
        assertThat(docs.get(0).indexStatus()).isEqualTo("STALE");
    }

    @Test
    @SuppressWarnings("unchecked")
    void adminReadinessRequiresAdminAndNeverExposesSecrets() {
        PreAuthorize classAuth = AdminController.class.getAnnotation(PreAuthorize.class);
        assertThat(classAuth).isNotNull();
        assertThat(classAuth.value()).contains("ADMIN");

        ObjectProvider<StringRedisTemplate> redisProvider = mock(ObjectProvider.class);
        ObjectProvider<AiModelInvoker> aiProvider = mock(ObjectProvider.class);
        ObjectProvider<RagEmbeddingSupport> embProvider = mock(ObjectProvider.class);
        AdminSettingsService settings = mock(AdminSettingsService.class);
        when(settings.isAiEnabled()).thenReturn(true);

        AiModelInvoker invoker = mock(AiModelInvoker.class);
        when(invoker.isMock()).thenReturn(true);
        when(aiProvider.getIfAvailable()).thenReturn(invoker);
        when(embProvider.getIfAvailable()).thenReturn(embedding);
        when(embedding.isMock()).thenReturn(true);

        AdminReadinessService readinessService = new AdminReadinessService(
            jdbc, redisProvider, aiProvider, embProvider, settings);
        var report = readinessService.check();
        assertThat(report.checks()).isNotEmpty();
        String serialized = report.toString().toLowerCase();
        assertThat(serialized).doesNotContain("api_key");
        assertThat(serialized).doesNotContain("sk-");
        assertThat(serialized).doesNotContain("password=");
    }
}
