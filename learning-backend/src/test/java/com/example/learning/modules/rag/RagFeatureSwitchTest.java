package com.example.learning.modules.rag;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.storage.FileStorageService;
import com.example.learning.storage.DocumentFileCleanupService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.util.unit.DataSize;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.util.List;
import java.sql.ResultSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class RagFeatureSwitchTest {
    private final AdminSettingsService settings = mock(AdminSettingsService.class);

    private PlatformTransactionManager transactionManager() {
        PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenAnswer(call -> mock(TransactionStatus.class));
        return manager;
    }

    @Test
    void disabledDocumentJobsRejectBeforeStorageAndDatabaseChanges() {
        doThrow(new BizException(503, "disabled")).when(settings).requireAiEnabled();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        RagEmbeddingSupport embedding = mock(RagEmbeddingSupport.class);
        DocumentParseSubService parser = mock(DocumentParseSubService.class);
        FileStorageService storage = mock(FileStorageService.class);
        DocumentRagService service = new DocumentRagService(jdbc, embedding, parser, storage,
            DataSize.ofMegabytes(20), settings, transactionManager(), mock(DocumentFileCleanupService.class));
        List<Runnable> operations = List.of(
            () -> service.ingestDocument(null, 1L, 2L, null, "course"),
            () -> service.reindexDocument(3L, 1L, true),
            () -> service.rebuildDocuments(2L, 1L, 1L, true)
        );
        for (Runnable operation : operations) assertDisabled(operation);
        verifyNoInteractions(jdbc, embedding, parser, storage);
    }

    @Test
    void disabledRagFacadeBlocksIndexAndSearchButKeepsPurgeAvailable() {
        doThrow(new BizException(503, "disabled")).when(settings).requireAiEnabled();
        RagIngestSubService ingest = mock(RagIngestSubService.class);
        RagSearchSubService search = mock(RagSearchSubService.class);
        RagService service = new RagService(ingest, search, settings);
        List<Runnable> operations = List.of(
            () -> service.upsertChunks("source", 1L, 2L, null, "course", List.of("text")),
            () -> service.ingestRawText("source", 1L, 2L, null, "course", "text"),
            () -> service.search("text", 2L, null, 1L, 5),
            () -> service.searchOwnedOnly("text", 2L, null, 1L, 5),
            () -> service.searchWithoutPrivate("text", 2L, null, 5),
            () -> service.searchEnhanced("text", 2L, null, 1L, 5, .5, true),
            () -> service.searchEnhancedWithoutPrivate("text", 2L, null, 5, .5, true),
            () -> service.searchCourseVisibleForStudent("text", 2L, 1L, 5),
            () -> service.searchCourseVisibleEnhancedForStudent("text", 2L, 1L, 5, .5, true)
        );
        for (Runnable operation : operations) assertDisabled(operation);
        verifyNoInteractions(ingest, search);
        when(ingest.purge("source", 2L, null, 1L)).thenReturn(3);
        assertThat(service.purge("source", 2L, null, 1L)).isEqualTo(3);
    }

    private void assertDisabled(Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOfSatisfying(BizException.class,
            error -> assertThat(error.getCode()).isEqualTo(503));
    }

    @SuppressWarnings("unchecked")
    @Test
    void reindexDoesNotDeletePreviousChunksWhenEmbeddingIsBlocked() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        RagEmbeddingSupport embedding = mock(RagEmbeddingSupport.class);
        DocumentParseSubService parser = mock(DocumentParseSubService.class);
        FileStorageService storage = mock(FileStorageService.class);
        DocumentRagService service = new DocumentRagService(jdbc, embedding, parser, storage,
            DataSize.ofMegabytes(20), settings, transactionManager(), mock(DocumentFileCleanupService.class));
        ResultSet row = mock(ResultSet.class);
        when(row.getLong("id")).thenReturn(3L);
        when(row.getObject("user_id")).thenReturn(1L);
        when(row.getObject("course_id")).thenReturn(2L);
        when(row.getString("file_type")).thenReturn("txt");
        when(row.getString("file_path")).thenReturn("saved.txt");
        when(row.getString("visibility")).thenReturn("course");
        when(row.getInt("chunk_count")).thenReturn(5);
        when(jdbc.query(anyString(), any(Object[].class), any(RowMapper.class))).thenAnswer(call -> {
            RowMapper<?> mapper = call.getArgument(2);
            return List.of(mapper.mapRow(row, 0));
        });
        byte[] data = "saved text".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        when(storage.readStoredBytes("saved.txt")).thenReturn(data);
        var pages = List.of(new DocumentParseSubService.PageText(1, "saved text"));
        when(parser.parseByType("txt", data)).thenReturn(pages);
        when(parser.buildChunks(pages)).thenReturn(List.of(new DocumentParseSubService.ChunkPayload(0, 1, "saved text")));
        when(embedding.generateEmbeddings(List.of("saved text"))).thenThrow(new BizException(503, "disabled"));
        assertDisabled(() -> service.reindexDocument(3L, 1L, true));
        verify(jdbc, never()).update(startsWith("DELETE"), any(Object[].class));
        verify(jdbc, never()).update("UPDATE document SET status = ?, chunk_count = ? WHERE id = ?", "FAILED", 5, 3L);
    }
}
