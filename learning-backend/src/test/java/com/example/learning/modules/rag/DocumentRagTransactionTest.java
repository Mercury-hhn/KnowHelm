package com.example.learning.modules.rag;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.storage.FileStorageService;
import com.example.learning.storage.DocumentFileCleanupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.util.unit.DataSize;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real JDBC transactions in isolated H2; PostgreSQL vector insertion is deliberately fault-injected. */
class DocumentRagTransactionTest {
    private JdbcTemplate jdbc;
    private RagEmbeddingSupport embedding;
    private DocumentParseSubService parser;
    private FileStorageService storage;
    private DocumentRagService service;

    @BeforeEach
    void setup() {
        var dataSource = new DriverManagerDataSource("jdbc:h2:mem:reindex_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = spy(new JdbcTemplate(dataSource));
        jdbc.execute("CREATE TABLE document (id BIGINT PRIMARY KEY, user_id BIGINT, course_id BIGINT, class_id BIGINT, visibility VARCHAR, file_name VARCHAR, file_type VARCHAR, file_url VARCHAR, file_path VARCHAR, status VARCHAR, chunk_count INT, upload_time TIMESTAMP)");
        jdbc.execute("CREATE TABLE qa_chunk (source VARCHAR, content VARCHAR)");
        embedding = mock(RagEmbeddingSupport.class);
        parser = mock(DocumentParseSubService.class);
        storage = mock(FileStorageService.class);
        service = new DocumentRagService(jdbc, embedding, parser, storage, DataSize.ofMegabytes(20),
            mock(AdminSettingsService.class), new DataSourceTransactionManager(dataSource), mock(DocumentFileCleanupService.class));
        when(storage.readStoredBytes(anyString())).thenAnswer(call -> ((String) call.getArgument(0)).getBytes());
        when(parser.parseByType(eq("txt"), any())).thenAnswer(call ->
            List.of(new DocumentParseSubService.PageText(1, new String((byte[]) call.getArgument(1)))));
        when(parser.buildChunks(anyList())).thenAnswer(call -> {
            List<DocumentParseSubService.PageText> pages = call.getArgument(0);
            return pages.get(0).text().equals("empty.txt") ? List.of()
                : List.of(new DocumentParseSubService.ChunkPayload(0, 1, "replacement"));
        });
        when(embedding.generateEmbeddings(anyList())).thenReturn(List.of(List.of(1d)));
    }

    private void seed(long id, String path) {
        jdbc.update("INSERT INTO document VALUES (?,1,10,NULL,'course','lesson','txt','/files/lesson',?,'READY',1,CURRENT_TIMESTAMP)", id, path);
        jdbc.update("INSERT INTO qa_chunk VALUES (?, 'old content')", "doc:" + id);
    }

    private void failAfterPartialInsertion() {
        doAnswer(call -> {
            // The deletion already occurred. A partial write must roll back with it.
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM qa_chunk WHERE source='doc:1'", Integer.class)).isZero();
            jdbc.update("INSERT INTO qa_chunk VALUES ('doc:1', 'partial replacement')");
            throw new org.springframework.dao.DataIntegrityViolationException("injected replacement failure");
        }).when(jdbc).batchUpdate(startsWith("INSERT INTO qa_chunk"), any(BatchPreparedStatementSetter.class));
    }

    private void assertOldDocumentRetained() {
        assertThat(jdbc.queryForObject("SELECT content FROM qa_chunk WHERE source='doc:1'", String.class)).isEqualTo("old content");
        assertThat(jdbc.queryForObject("SELECT status FROM document WHERE id=1", String.class)).isEqualTo("READY");
        assertThat(jdbc.queryForObject("SELECT chunk_count FROM document WHERE id=1", Integer.class)).isEqualTo(1);
    }

    @Test
    void singleReindexRollsBackDeletionPartialInsertionAndMetadata() {
        seed(1, "lesson.txt");
        failAfterPartialInsertion();
        assertThatThrownBy(() -> service.reindexDocument(1L, 1L, false)).isInstanceOf(BizException.class);
        assertOldDocumentRetained();
    }

    @Test
    void bulkUsesIndependentTransactionsAndContinuesAfterFailure() {
        seed(1, "lesson.txt");
        seed(2, "empty.txt");
        failAfterPartialInsertion();
        var result = service.rebuildDocuments(10L, null, 99L, true);
        assertThat(result.total()).isEqualTo(2);
        assertThat(result.succeeded()).isEqualTo(1);
        assertThat(result.failedIds()).containsExactly(1L);
        assertOldDocumentRetained();
        assertThat(jdbc.queryForObject("SELECT status FROM document WHERE id=2", String.class)).isEqualTo("EMPTY");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM qa_chunk WHERE source='doc:2'", Integer.class)).isZero();
    }

    @Test
    void authorizationFailureDoesNotModifyExistingIndex() {
        seed(1, "lesson.txt");
        assertThatThrownBy(() -> service.reindexDocument(1L, 2L, false))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
        assertOldDocumentRetained();
        verifyNoInteractions(storage, parser, embedding);
    }
}
