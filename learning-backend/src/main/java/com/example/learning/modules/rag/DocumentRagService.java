package com.example.learning.modules.rag;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.rag.model.RagDocumentView;
import com.example.learning.modules.rag.model.RagIndexStatusView;
import com.example.learning.modules.rag.model.RagRebuildResultView;
import com.example.learning.storage.FileStorageService;
import com.example.learning.storage.DocumentFileCleanupService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 文档入库 + 切分 + 向量化（pgvector）。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "rag.enabled", havingValue = "true")
public class DocumentRagService {

    private static final int INDEX_CHECKPOINT_BATCH_SIZE = 16;

    private final JdbcTemplate jdbcTemplate;
    private final RagEmbeddingSupport embeddingSupport;
    private final DocumentParseSubService parseSubService;
    private final FileStorageService storageService;
    private final DataSize maxContentSize;
    private final AdminSettingsService adminSettingsService;
    private final TransactionTemplate reindexTransaction;
    private final TransactionTemplate documentTransaction;
    private final DocumentFileCleanupService fileCleanup;
    @Autowired(required = false)
    private DocumentFigureService documentFigureService;

    public void setDocumentFigureService(DocumentFigureService documentFigureService) {
        this.documentFigureService = documentFigureService;
    }

    public DocumentRagService(@Qualifier("pgJdbcTemplate") JdbcTemplate jdbcTemplate,
                              RagEmbeddingSupport embeddingSupport,
                              DocumentParseSubService parseSubService,
                              FileStorageService storageService,
                              @Value("${rag.max-content-size:20MB}") DataSize maxContentSize,
                              AdminSettingsService adminSettingsService,
                              PlatformTransactionManager transactionManager,
                              DocumentFileCleanupService fileCleanup) {
        this.jdbcTemplate = jdbcTemplate;
        this.embeddingSupport = embeddingSupport;
        this.parseSubService = parseSubService;
        this.storageService = storageService;
        this.maxContentSize = maxContentSize;
        this.adminSettingsService = Objects.requireNonNull(adminSettingsService);
        this.reindexTransaction = new TransactionTemplate(transactionManager);
        this.reindexTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.documentTransaction = new TransactionTemplate(transactionManager);
        this.fileCleanup = fileCleanup;
    }

    /**
     * 查询用户上传的文档列表（含模型版本漂移 STALE 检测与断点检查点信息）。
     */
    public List<RagDocumentView> listDocuments(Long userId, Long courseId, boolean privileged) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (!privileged) {
            where.append(" AND user_id = ?");
            args.add(userId);
        }
        if (courseId != null) {
            where.append(" AND course_id = ?");
            args.add(courseId);
        }
        String extendedSql = """
            SELECT id, user_id, course_id, class_id, file_name, file_type, file_url, status, chunk_count, upload_time,
                   embedding_model, embedding_dim, index_version, last_indexed_chunk_index, index_status, index_error
            FROM document
            """ + where + " ORDER BY upload_time DESC";
        try {
            String currentModel = embeddingSupport.getEmbeddingModelName();
            int currentDim = embeddingSupport.getEmbeddingDim();
            return jdbcTemplate.query(extendedSql, args.toArray(), (rs, rowNum) -> {
                Timestamp uploaded = rs.getTimestamp("upload_time");
                LocalDateTime createdAt = uploaded == null ? null : uploaded.toLocalDateTime();
                String status = rs.getString("status");
                String docModel = rs.getString("embedding_model");
                Integer docDim = getInteger(rs.getObject("embedding_dim"));
                Integer indexVersion = getInteger(rs.getObject("index_version"));
                Integer lastIndexed = getInteger(rs.getObject("last_indexed_chunk_index"));
                String storedIndexStatus = rs.getString("index_status");
                String indexError = rs.getString("index_error");
                boolean stale = isModelDrifted(status, docModel, docDim, currentModel, currentDim);
                String effectiveIndexStatus = stale
                    ? "STALE"
                    : (StringUtils.hasText(storedIndexStatus) ? storedIndexStatus : status);
                return new RagDocumentView(
                    rs.getLong("id"),
                    getLong(rs.getObject("user_id")),
                    getLong(rs.getObject("course_id")),
                    getLong(rs.getObject("class_id")),
                    rs.getString("file_name"),
                    rs.getString("file_type"),
                    rs.getString("file_url"),
                    status,
                    rs.getInt("chunk_count"),
                    createdAt,
                    docModel,
                    docDim,
                    indexVersion == null ? 1 : indexVersion,
                    lastIndexed == null ? -1 : lastIndexed,
                    effectiveIndexStatus,
                    indexError,
                    stale
                );
            });
        } catch (InvalidDataAccessResourceUsageException legacyFallback) {
            String legacySql = """
                SELECT id, user_id, course_id, class_id, file_name, file_type, file_url, status, chunk_count, upload_time
                FROM document
                """ + where + " ORDER BY upload_time DESC";
            return jdbcTemplate.query(legacySql, args.toArray(), (rs, rowNum) -> {
                Timestamp uploaded = rs.getTimestamp("upload_time");
                LocalDateTime createdAt = uploaded == null ? null : uploaded.toLocalDateTime();
                return new RagDocumentView(
                    rs.getLong("id"),
                    getLong(rs.getObject("user_id")),
                    getLong(rs.getObject("course_id")),
                    getLong(rs.getObject("class_id")),
                    rs.getString("file_name"),
                    rs.getString("file_type"),
                    rs.getString("file_url"),
                    rs.getString("status"),
                    rs.getInt("chunk_count"),
                    createdAt
                );
            });
        }
    }

    /**
     * 上传文件 + 解析 + 切分 + 向量写入 qa_chunk（pgvector）。
     */
    public IngestResult ingestDocument(MultipartFile file,
                                       Long userId,
                                       Long courseId,
                                       Long classId,
                                       String visibility) {
        adminSettingsService.requireAiEnabled();
        String normalizedVisibility = normalizeVisibility(visibility);
        validateVisibilityScope(normalizedVisibility, courseId, classId);
        return documentTransaction.execute(status -> ingestInTransaction(file, userId, courseId, classId, normalizedVisibility));
    }

    private IngestResult ingestInTransaction(MultipartFile file, Long userId, Long courseId, Long classId,
                                             String normalizedVisibility) {
        FileStorageService.StoredFile stored = FileStorageService.withNamespace("documents", () -> storageService.store(file));
        deleteFileAfterCompletion(stored.relativePath(), TransactionSynchronization.STATUS_ROLLED_BACK);
        Long documentId = insertDocument(userId, courseId, classId, normalizedVisibility, stored);
        String source = documentSource(documentId);
        try {
            byte[] data = file.getBytes();
            List<DocumentParseSubService.PageText> pages = parseSubService.parseByType(stored.type(), data);
            List<DocumentParseSubService.ChunkPayload> chunks = parseSubService.buildChunks(pages);
            if (chunks.isEmpty()) {
                updateDocumentStatus(documentId, "EMPTY", 0);
                return new IngestResult(documentId, 0, stored.url(), "EMPTY");
            }
            checkTotalSize(chunks.stream().map(DocumentParseSubService.ChunkPayload::content).toList());
            if (chunks.size() > INDEX_CHECKPOINT_BATCH_SIZE) {
                ingestBatchedWithCheckpoints(
                    documentId, source, userId, courseId, classId, normalizedVisibility, stored, chunks, 0, userId, "INGEST");
                tryExtractPdfFigures(documentId, courseId, stored.type(), data, pages);
                return new IngestResult(documentId, chunks.size(), stored.url(), "READY");
            }
            List<String> contents = chunks.stream().map(DocumentParseSubService.ChunkPayload::content).toList();
            List<List<Double>> vectors = embeddingSupport.generateEmbeddings(contents);
            if (vectors.size() != chunks.size()) {
                throw new BizException(500, "向量生成失败，数量不一致");
            }
            purgeQaChunksBySource(source);
            insertQaChunks(documentId, source, userId, courseId, classId, normalizedVisibility, stored, chunks, vectors);
            updateDocumentStatus(documentId, "READY", chunks.size());
            tryUpdateReadyVersionMetadata(documentId, chunks.size() - 1, false);
            tryExtractPdfFigures(documentId, courseId, stored.type(), data, pages);
            log.info("[RAG][DOC] document={} chunks={} type={} user={} course={} class={}",
                documentId, chunks.size(), stored.type(), userId, courseId, classId);
            return new IngestResult(documentId, chunks.size(), stored.url(), "READY");
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(500, "文档入库失败：" + ex.getMessage());
        }
    }

    /**
     * 断点续跑文档向量索引：从上次成功检查点 last_indexed_chunk_index + 1 继续分批向量化，
     * 不重复计算已完成分块。
     */
    public IngestResult resumeIndexDocument(Long documentId, Long requesterUserId, boolean privileged) {
        adminSettingsService.requireAiEnabled();
        DocumentRow document = reindexTransaction.execute(status -> requireDocument(documentId));
        if (!privileged && !Objects.equals(document.userId(), requesterUserId)) {
            throw new BizException(403, "无权限操作该文档");
        }
        String normalizedVisibility = normalizeVisibility(document.visibility());
        validateVisibilityScope(normalizedVisibility, document.courseId(), document.classId());

        byte[] data = storageService.readStoredBytes(document.filePath());
        List<DocumentParseSubService.PageText> pages = parseSubService.parseByType(document.fileType(), data);
        List<DocumentParseSubService.ChunkPayload> chunks = parseSubService.buildChunks(pages);
        String source = documentSource(documentId);
        if (chunks.isEmpty()) {
            reindexTransaction.executeWithoutResult(status -> {
                purgeQaChunksBySource(source);
                updateDocumentStatus(documentId, "EMPTY", 0);
                tryMarkCheckpoint(documentId, "EMPTY", 0, -1, null);
            });
            return new IngestResult(documentId, 0, document.fileUrl(), "EMPTY");
        }
        checkTotalSize(chunks.stream().map(DocumentParseSubService.ChunkPayload::content).toList());

        int lastIndexed = readLastIndexedChunkIndex(documentId);
        int startIndex = lastIndexed < 0 ? 0 : Math.min(lastIndexed + 1, chunks.size());
        FileStorageService.StoredFile stored = new FileStorageService.StoredFile(
            document.fileUrl(), document.filePath(), 0L, document.fileType(), document.fileName());
        if (startIndex >= chunks.size()) {
            reindexTransaction.executeWithoutResult(status -> {
                updateDocumentStatus(documentId, "READY", chunks.size());
                tryUpdateReadyVersionMetadata(documentId, chunks.size() - 1, true);
            });
            return new IngestResult(documentId, chunks.size(), document.fileUrl(), "READY");
        }
        ingestBatchedWithCheckpoints(
            documentId, source, document.userId(), document.courseId(), document.classId(),
            normalizedVisibility, stored, chunks, startIndex, requesterUserId, "RESUME");
        tryExtractPdfFigures(documentId, document.courseId(), document.fileType(), data, pages);
        return new IngestResult(documentId, chunks.size(), document.fileUrl(), "READY");
    }

    /**
     * 重新向量化指定文档：读取已存储文件，清理旧切片并重建 qa_chunk。
     */
    public IngestResult reindexDocument(Long documentId, Long requesterUserId, boolean privileged) {
        adminSettingsService.requireAiEnabled();
        // Check first if multi-batch checkpointing should run outside monolithic rollback
        DocumentRow preCheck = reindexTransaction.execute(status -> requireDocument(documentId));
        if (!privileged && !Objects.equals(preCheck.userId(), requesterUserId)) {
            throw new BizException(403, "无权限操作该文档");
        }
        byte[] preData = storageService.readStoredBytes(preCheck.filePath());
        List<DocumentParseSubService.PageText> prePages = parseSubService.parseByType(preCheck.fileType(), preData);
        List<DocumentParseSubService.ChunkPayload> preChunks = parseSubService.buildChunks(prePages);
        if (preChunks.size() > INDEX_CHECKPOINT_BATCH_SIZE) {
            checkTotalSize(preChunks.stream().map(DocumentParseSubService.ChunkPayload::content).toList());
            String normalizedVisibility = normalizeVisibility(preCheck.visibility());
            validateVisibilityScope(normalizedVisibility, preCheck.courseId(), preCheck.classId());
            FileStorageService.StoredFile stored = new FileStorageService.StoredFile(
                preCheck.fileUrl(), preCheck.filePath(), 0L, preCheck.fileType(), preCheck.fileName());
            ingestBatchedWithCheckpoints(
                documentId, documentSource(documentId), preCheck.userId(), preCheck.courseId(), preCheck.classId(),
                normalizedVisibility, stored, preChunks, 0, requesterUserId, "REINDEX");
            tryExtractPdfFigures(documentId, preCheck.courseId(), preCheck.fileType(), preData, prePages);
            return new IngestResult(documentId, preChunks.size(), preCheck.fileUrl(), "READY");
        }
        // Bulk calls are self-invocations: use an explicit transaction for every document.
        try {
            return reindexTransaction.execute(status -> reindexInTransaction(documentId, requesterUserId, privileged));
        } catch (ReindexPersistenceFailure failure) {
            // P1-08: 仅对原本非 READY 的文档在独立新事务中落库 FAILED；原为 READY 的文档通过主事务回滚保留旧可用索引
            if (!"READY".equalsIgnoreCase(failure.previousStatus)
                && failure.previousChunkCount <= 0
                && failure.causeBiz.getCode() != 503) {
                persistFailedStatusInNewTransaction(documentId, failure.previousChunkCount);
            }
            throw failure.causeBiz;
        }
    }

    private void persistFailedStatusInNewTransaction(Long documentId, int chunkCount) {
        try {
            reindexTransaction.executeWithoutResult(status -> updateDocumentStatus(documentId, "FAILED", chunkCount));
        } catch (Exception statusEx) {
            log.warn("[RAG][DOC][REINDEX] Failed to persist FAILED status for document={}: {}", documentId, statusEx.getMessage());
        }
    }

    private static final class ReindexPersistenceFailure extends RuntimeException {
        private final String previousStatus;
        private final int previousChunkCount;
        private final BizException causeBiz;

        private ReindexPersistenceFailure(String previousStatus, int previousChunkCount, BizException causeBiz) {
            super(causeBiz);
            this.previousStatus = previousStatus;
            this.previousChunkCount = previousChunkCount;
            this.causeBiz = causeBiz;
        }
    }

    private IngestResult reindexInTransaction(Long documentId, Long requesterUserId, boolean privileged) {
        DocumentRow document = requireDocument(documentId);
        adminSettingsService.requireAiEnabled();
        if (!privileged && !Objects.equals(document.userId(), requesterUserId)) {
            throw new BizException(403, "无权限操作该文档");
        }

        updateDocumentStatus(documentId, "PARSING", document.chunkCount());
        String source = documentSource(documentId);
        try {
            byte[] data = storageService.readStoredBytes(document.filePath());
            List<DocumentParseSubService.PageText> pages = parseSubService.parseByType(document.fileType(), data);
            List<DocumentParseSubService.ChunkPayload> chunks = parseSubService.buildChunks(pages);
            if (chunks.isEmpty()) {
                purgeQaChunksBySource(source);
                updateDocumentStatus(documentId, "EMPTY", 0);
                return new IngestResult(documentId, 0, document.fileUrl(), "EMPTY");
            }
            checkTotalSize(chunks.stream().map(DocumentParseSubService.ChunkPayload::content).toList());
            List<String> contents = chunks.stream().map(DocumentParseSubService.ChunkPayload::content).toList();
            List<List<Double>> vectors = embeddingSupport.generateEmbeddings(contents);
            if (vectors.size() != chunks.size()) {
                throw new BizException(500, "向量生成失败，数量不一致");
            }
            String normalizedVisibility = normalizeVisibility(document.visibility());
            validateVisibilityScope(normalizedVisibility, document.courseId(), document.classId());
            // Keep the previous index until replacement vectors are ready, including bulk rebuilds.
            purgeQaChunksBySource(source);
            insertQaChunks(documentId, source, document.userId(), document.courseId(), document.classId(),
                normalizedVisibility, new FileStorageService.StoredFile(document.fileUrl(), document.filePath(), 0L,
                    document.fileType(), document.fileName()), chunks, vectors);
            updateDocumentStatus(documentId, "READY", chunks.size());
            tryExtractPdfFigures(documentId, document.courseId(), document.fileType(), data, pages);
            log.info("[RAG][DOC][REINDEX] document={} chunks={} type={} user={} course={} class={}",
                documentId, chunks.size(), document.fileType(), document.userId(), document.courseId(), document.classId());
            return new IngestResult(documentId, chunks.size(), document.fileUrl(), "READY");
        } catch (BizException ex) {
            // P1-08: 包装后由外层区分是否需在独立事务持久化 FAILED
            log.error("[RAG][DOC][REINDEX] Failed to reindex document {}", documentId, ex);
            throw new ReindexPersistenceFailure(document.status(), document.chunkCount(), ex);
        } catch (Exception ex) {
            log.error("[RAG][DOC][REINDEX] Failed to reindex document {}", documentId, ex);
            throw new ReindexPersistenceFailure(document.status(), document.chunkCount(), new BizException(500, "文档重建失败：" + ex.getMessage()));
        }
    }

    /**
     * 删除文档，并同步清理 qa_chunk 中对应切片。
     */
    public int deleteDocument(Long documentId, Long requesterUserId, boolean privileged) {
        return documentTransaction.execute(status -> deleteInTransaction(documentId, requesterUserId, privileged));
    }

    private int deleteInTransaction(Long documentId, Long requesterUserId, boolean privileged) {
        DocumentRow document = requireDocument(documentId);
        if (!privileged && !Objects.equals(document.userId(), requesterUserId)) {
            throw new BizException(403, "无权限操作该文档");
        }
        String source = documentSource(documentId);
        int purged = purgeQaChunksBySource(source);
        if (documentFigureService != null) {
            documentFigureService.deleteFiguresForDocument(documentId);
        }
        jdbcTemplate.update("DELETE FROM document WHERE id = ?", documentId);
        fileCleanup.enqueueAfterCommit(document.filePath());
        return purged;
    }

    private void deleteFileAfterCompletion(String path, int expectedStatus) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != expectedStatus) return;
                try {
                    fileCleanup.enqueueRolledBackUpload(path);
                } catch (Exception ex) {
                    // The database outcome is already final; never report a rolled-back deletion.
                    log.warn("[RAG][DOC][FILE-CLEANUP] completion={} path={} error={}", status, path, ex.getMessage());
                }
            }
        });
    }

    /**
     * 查看当前向量索引与文档入库状态（管理端）。
     */
    public RagIndexStatusView indexStatus(Long courseId, Long ownerId) {
        StringBuilder chunkWhere = new StringBuilder(" WHERE 1=1");
        List<Object> chunkArgs = new ArrayList<>();
        if (courseId != null) {
            chunkWhere.append(" AND course_id = ?");
            chunkArgs.add(courseId);
        }
        if (ownerId != null) {
            chunkWhere.append(" AND owner_id = ?");
            chunkArgs.add(ownerId);
        }

        Long totalChunks = jdbcTemplate.queryForObject(
            // SECURITY-001 FIX: chunkWhere是内部构建的WHERE子句，已审查安全 ✅
            "SELECT COUNT(*) FROM qa_chunk" + chunkWhere,
            chunkArgs.toArray(),
            Long.class
        );

        List<RagIndexStatusView.VisibilityStatView> visibilityStats = jdbcTemplate.query(
            // SECURITY-001 FIX: chunkWhere是内部构建的WHERE子句，已审查安全 ✅
            "SELECT COALESCE(visibility,'course') AS visibility, COUNT(*) AS count FROM qa_chunk" + chunkWhere + " GROUP BY 1 ORDER BY 2 DESC",
            chunkArgs.toArray(),
            (rs, rowNum) -> new RagIndexStatusView.VisibilityStatView(
                rs.getString("visibility"),
                rs.getLong("count")
            )
        );

        StringBuilder docWhere = new StringBuilder(" WHERE 1=1");
        List<Object> docArgs = new ArrayList<>();
        if (courseId != null) {
            docWhere.append(" AND course_id = ?");
            docArgs.add(courseId);
        }
        if (ownerId != null) {
            docWhere.append(" AND user_id = ?");
            docArgs.add(ownerId);
        }

        Long totalDocs = jdbcTemplate.queryForObject(
            // SECURITY-001 FIX: docWhere是内部构建的WHERE子句，已审查安全 ✅
            "SELECT COUNT(*) FROM document" + docWhere,
            docArgs.toArray(),
            Long.class
        );
        Long readyDocs = jdbcTemplate.queryForObject(
            // SECURITY-001 FIX: docWhere是内部构建的WHERE子句，已审查安全 ✅
            "SELECT COUNT(*) FROM document" + docWhere + " AND status = 'READY'",
            docArgs.toArray(),
            Long.class
        );

        return new RagIndexStatusView(
            new RagIndexStatusView.ChunkStatusView(
                totalChunks == null ? 0 : totalChunks,
                visibilityStats
            ),
            new RagIndexStatusView.DocumentStatusView(
                totalDocs == null ? 0 : totalDocs,
                readyDocs == null ? 0 : readyDocs
            )
        );
    }

    /**
     * 批量重建文档向量索引：按 courseId / ownerId 过滤。
     */
    public RagRebuildResultView rebuildDocuments(Long courseId, Long ownerId, Long requesterUserId, boolean privileged) {
        adminSettingsService.requireAiEnabled();
        if (!privileged) {
            throw new BizException(403, "无权限执行重建");
        }
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (courseId != null) {
            where.append(" AND course_id = ?");
            args.add(courseId);
        }
        if (ownerId != null) {
            where.append(" AND user_id = ?");
            args.add(ownerId);
        }
        List<Long> docIds = jdbcTemplate.query(
            // SECURITY-001 FIX: where是内部构建的WHERE子句，已审查安全 ✅
            "SELECT id FROM document" + where + " ORDER BY upload_time DESC",
            args.toArray(),
            (rs, rowNum) -> rs.getLong("id")
        );
        if (docIds == null || docIds.isEmpty()) {
            return new RagRebuildResultView(0, 0, 0, List.of());
        }

        int succeeded = 0;
        List<Long> failedIds = new ArrayList<>();
        for (Long id : docIds) {
            try {
                reindexDocument(id, requesterUserId, true);
                succeeded++;
            } catch (Exception ex) {
                failedIds.add(id);
                log.warn("[RAG][DOC][REBUILD] failed | doc={} | msg={}", id, ex.getMessage());
            }
        }
        return new RagRebuildResultView(docIds.size(), succeeded, docIds.size() - succeeded, failedIds);
    }

    private Long insertDocument(Long userId, Long courseId, Long classId, String visibility, FileStorageService.StoredFile stored) {
        String sql = """
            INSERT INTO document (user_id, course_id, class_id, visibility, file_name, file_type, file_url, file_path, status, upload_time)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PARSING', now())
            """;
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, new String[]{"id"});
            ps.setObject(1, userId);
            ps.setObject(2, courseId);
            ps.setObject(3, classId);
            ps.setString(4, visibility);
            ps.setString(5, stored.originalName());
            ps.setString(6, stored.type());
            ps.setString(7, stored.url());
            ps.setString(8, stored.relativePath());
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new BizException(500, "无法写入 document 记录");
        }
        return key.longValue();
    }

    private void updateDocumentStatus(Long documentId, String status, int chunkCount) {
        jdbcTemplate.update("UPDATE document SET status = ?, chunk_count = ? WHERE id = ?", status, chunkCount, documentId);
    }

    private void checkTotalSize(List<String> contents) {
        long total = contents.stream()
            .filter(Objects::nonNull)
            .map(String::trim)
            .mapToLong(String::length)
            .sum();
        if (total > maxContentSize.toBytes()) {
            long maxMB = maxContentSize.toMegabytes();
            long totalKB = total / 1024;
            throw new BizException(400, 
                String.format("文档内容超过限制：当前 %dKB，最大允许 %dMB。请尝试减少文档页数或压缩内容。", 
                              totalKB, maxMB));
        }
    }

    private void insertQaChunks(Long documentId,
                                String source,
                                Long ownerId,
                                Long courseId,
                                Long classId,
                                String visibility,
                                FileStorageService.StoredFile stored,
                                List<DocumentParseSubService.ChunkPayload> chunks,
                                List<List<Double>> vectors) {
        String sql = """
            INSERT INTO qa_chunk (source, owner_id, course_id, class_id, visibility, content, embedding, meta, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?::vector, ?::jsonb, now(), now())
            """;

        Map<String, Object> baseMeta = new HashMap<>();
        baseMeta.put("documentId", documentId);
        baseMeta.put("fileName", stored.originalName());
        baseMeta.put("fileType", stored.type());
        baseMeta.put("fileUrl", stored.url());

        jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws java.sql.SQLException {
                DocumentParseSubService.ChunkPayload chunk = chunks.get(i);
                ps.setString(1, source);
                ps.setObject(2, ownerId);
                ps.setObject(3, courseId);
                ps.setObject(4, classId);
                ps.setString(5, visibility);
                ps.setString(6, chunk.content());
                ps.setString(7, embeddingSupport.toPgVector(vectors.get(i)));

                Map<String, Object> meta = new HashMap<>(baseMeta);
                meta.put("chunkIndex", chunk.index());
                meta.put("page", chunk.page());
                meta.put("length", chunk.content() == null ? 0 : chunk.content().length());
                ps.setString(8, embeddingSupport.toJson(meta));
            }

            @Override
            public int getBatchSize() {
                return chunks.size();
            }
        });
    }

    private int purgeQaChunksBySource(String source) {
        return jdbcTemplate.update("DELETE FROM qa_chunk WHERE source = ?", source);
    }

    private String documentSource(Long documentId) {
        return "doc:" + documentId;
    }

    private String normalizeVisibility(String visibility) {
        if (!StringUtils.hasText(visibility)) {
            return "course";
        }
        String normalized = visibility.trim().toLowerCase();
        return switch (normalized) {
            case "course", "class", "private" -> normalized;
            default -> throw new BizException(400, "不支持的可见范围：" + visibility);
        };
    }

    private void validateVisibilityScope(String visibility, Long courseId, Long classId) {
        if ("course".equalsIgnoreCase(visibility) && courseId == null) {
            throw new BizException(400, "course 可见范围需要 courseId");
        }
        if ("class".equalsIgnoreCase(visibility) && classId == null) {
            throw new BizException(400, "class 可见范围需要 classId");
        }
    }

    private DocumentRow requireDocument(Long documentId) {
        String sql = """
            SELECT id, user_id, course_id, class_id, visibility, file_name, file_type, file_url, file_path, status, chunk_count
            FROM document
            WHERE id = ?
            FOR UPDATE
            """;
        List<DocumentRow> documents = jdbcTemplate.query(sql, new Object[]{documentId}, (rs, rowNum) -> new DocumentRow(
            rs.getLong("id"),
            getLong(rs.getObject("user_id")),
            getLong(rs.getObject("course_id")),
            getLong(rs.getObject("class_id")),
            rs.getString("file_name"),
            rs.getString("file_type"),
            rs.getString("file_url"),
            rs.getString("file_path"),
            rs.getString("status"),
            rs.getInt("chunk_count"),
            rs.getString("visibility")
        ));
        if (documents == null || documents.isEmpty()) {
            throw new BizException(404, "文档不存在");
        }
        return documents.get(0);
    }

    private Long getLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(value.toString());
        } catch (Exception ex) {
            return null;
        }
    }

    private Integer getInteger(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(value.toString());
        } catch (Exception ex) {
            return null;
        }
    }

    private boolean isModelDrifted(String status,
                                   String docModel,
                                   Integer docDim,
                                   String currentModel,
                                   int currentDim) {
        if (!"READY".equalsIgnoreCase(status)) {
            return false;
        }
        boolean modelDiffers = StringUtils.hasText(docModel) && StringUtils.hasText(currentModel)
            && !docModel.trim().equals(currentModel.trim());
        boolean dimDiffers = docDim != null && docDim > 0 && docDim != currentDim;
        return modelDiffers || dimDiffers;
    }

    private int readLastIndexedChunkIndex(Long documentId) {
        try {
            Integer idx = jdbcTemplate.queryForObject(
                "SELECT COALESCE(last_indexed_chunk_index, -1) FROM document WHERE id = ?",
                Integer.class, documentId);
            return idx == null ? -1 : idx;
        } catch (Exception ignored) {
            return -1;
        }
    }

    private void ingestBatchedWithCheckpoints(Long documentId,
                                              String source,
                                              Long ownerId,
                                              Long courseId,
                                              Long classId,
                                              String visibility,
                                              FileStorageService.StoredFile stored,
                                              List<DocumentParseSubService.ChunkPayload> chunks,
                                              int startIndex,
                                              Long triggerUserId,
                                              String jobType) {
        long startMs = System.currentTimeMillis();
        if (startIndex <= 0) {
            reindexTransaction.executeWithoutResult(status -> {
                purgeQaChunksBySource(source);
                updateDocumentStatus(documentId, "INDEXING", 0);
                tryMarkCheckpoint(documentId, "INDEXING", 0, -1, null);
            });
        } else {
            reindexTransaction.executeWithoutResult(status -> {
                updateDocumentStatus(documentId, "INDEXING", startIndex);
                tryMarkCheckpoint(documentId, "INDEXING", startIndex, startIndex - 1, null);
            });
        }

        int lastSucceededIndex = startIndex - 1;
        int succeededInJob = 0;
        for (int from = startIndex; from < chunks.size(); from += INDEX_CHECKPOINT_BATCH_SIZE) {
            int to = Math.min(from + INDEX_CHECKPOINT_BATCH_SIZE, chunks.size());
            List<DocumentParseSubService.ChunkPayload> batch = chunks.subList(from, to);
            List<String> batchTexts = batch.stream().map(DocumentParseSubService.ChunkPayload::content).toList();
            try {
                List<List<Double>> vectors = embeddingSupport.generateEmbeddings(batchTexts);
                if (vectors == null || vectors.size() != batch.size()) {
                    throw new BizException(500, "批次向量数量不匹配");
                }
                final int batchEndIdx = to - 1;
                final int totalWritten = to;
                reindexTransaction.executeWithoutResult(status -> {
                    insertQaChunks(documentId, source, ownerId, courseId, classId, visibility, stored, batch, vectors);
                    updateDocumentStatus(documentId, "INDEXING", totalWritten);
                    tryMarkCheckpoint(documentId, "INDEXING", totalWritten, batchEndIdx, null);
                });
                lastSucceededIndex = batchEndIdx;
                succeededInJob += batch.size();
            } catch (RuntimeException ex) {
                final int checkpointIdx = lastSucceededIndex;
                final int savedCount = Math.max(0, checkpointIdx + 1);
                final int remainingFailed = chunks.size() - savedCount;
                final String errMsg = safeErrorMessage(ex);
                reindexTransaction.executeWithoutResult(status -> {
                    updateDocumentStatus(documentId, "PARTIAL", savedCount);
                    tryMarkCheckpoint(documentId, "PARTIAL", savedCount, checkpointIdx, errMsg);
                    tryRecordIndexJob(documentId, triggerUserId, jobType, "PARTIAL",
                        chunks.size(), savedCount, remainingFailed, startIndex, checkpointIdx, errMsg,
                        System.currentTimeMillis() - startMs);
                });
                throw ex;
            }
        }

        final int finalLastIdx = chunks.size() - 1;
        final int totalSucceeded = succeededInJob;
        reindexTransaction.executeWithoutResult(status -> {
            updateDocumentStatus(documentId, "READY", chunks.size());
            tryUpdateReadyVersionMetadata(documentId, finalLastIdx, "RESUME".equals(jobType) || "REINDEX".equals(jobType));
            tryRecordIndexJob(documentId, triggerUserId, jobType, "READY",
                chunks.size(), totalSucceeded, 0, startIndex, finalLastIdx, null,
                System.currentTimeMillis() - startMs);
        });
    }

    private void tryMarkCheckpoint(Long documentId, String indexStatus, int chunkCount, int lastChunkIndex, String error) {
        try {
            jdbcTemplate.update("""
                UPDATE document
                   SET chunk_count = ?,
                       last_indexed_chunk_index = ?,
                       index_status = ?,
                       index_error = ?
                 WHERE id = ?
                """, chunkCount, lastChunkIndex, indexStatus, error, documentId);
        } catch (Exception ignored) {
            // H2 legacy schema compatibility in older unit tests
        }
    }

    private void tryUpdateReadyVersionMetadata(Long documentId, int lastChunkIndex, boolean incrementVersion) {
        try {
            String sql = incrementVersion
                ? """
                    UPDATE document
                       SET embedding_model = ?,
                           embedding_dim = ?,
                           index_version = COALESCE(index_version, 0) + 1,
                           last_indexed_chunk_index = ?,
                           index_status = 'READY',
                           index_error = NULL
                     WHERE id = ?
                    """
                : """
                    UPDATE document
                       SET embedding_model = ?,
                           embedding_dim = ?,
                           index_version = COALESCE(index_version, 1),
                           last_indexed_chunk_index = ?,
                           index_status = 'READY',
                           index_error = NULL
                     WHERE id = ?
                    """;
            jdbcTemplate.update(
                sql,
                embeddingSupport.getEmbeddingModelName(),
                embeddingSupport.getEmbeddingDim(),
                lastChunkIndex,
                documentId
            );
        } catch (Exception ignored) {
            // H2 legacy schema compatibility
        }
    }

    private void tryRecordIndexJob(Long documentId,
                                   Long triggerUserId,
                                   String jobType,
                                   String status,
                                   int totalChunks,
                                   int succeededChunks,
                                   int failedChunks,
                                   int startChunkIndex,
                                   int lastChunkIndex,
                                   String errorMessage,
                                   long durationMs) {
        try {
            jdbcTemplate.update("""
                INSERT INTO rag_index_job (
                    document_id, trigger_user_id, job_type, status,
                    total_chunks, succeeded_chunks, failed_chunks,
                    start_chunk_index, last_chunk_index, error_message, duration_ms, finished_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """,
                documentId, triggerUserId, jobType, status,
                totalChunks, succeededChunks, failedChunks,
                startChunkIndex, lastChunkIndex, errorMessage, durationMs
            );
        } catch (Exception ignored) {
            // H2 legacy schema compatibility
        }
    }

    private String safeErrorMessage(Throwable ex) {
        if (ex == null || !StringUtils.hasText(ex.getMessage())) {
            return "INDEX_FAILED";
        }
        String msg = ex.getMessage().trim();
        return msg.length() > 400 ? msg.substring(0, 400) : msg;
    }


    private void tryExtractPdfFigures(Long documentId,
                                      Long courseId,
                                      String fileType,
                                      byte[] data,
                                      List<DocumentParseSubService.PageText> pages) {
        if (documentFigureService == null || !"pdf".equalsIgnoreCase(fileType) || data == null || data.length == 0) {
            return;
        }
        try {
            List<DocumentParseSubService.ExtractedFigure> extracted = parseSubService.extractPdfFigures(data, pages);
            if (extracted != null && !extracted.isEmpty()) {
                documentFigureService.saveExtractedFigures(documentId, courseId, extracted);
            }
        } catch (Exception ex) {
            log.warn("[RAG][FIGURE] Extract skipped doc={}: {}", documentId, ex.getMessage());
        }
    }

    public record IngestResult(Long documentId, int chunkCount, String fileUrl, String status) {
    }

    private record DocumentRow(
        Long id,
        Long userId,
        Long courseId,
        Long classId,
        String fileName,
        String fileType,
        String fileUrl,
        String filePath,
        String status,
        int chunkCount,
        String visibility
    ) {
    }

}
