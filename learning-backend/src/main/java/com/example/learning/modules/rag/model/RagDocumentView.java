package com.example.learning.modules.rag.model;

import java.time.LocalDateTime;

/**
 * 文档列表视图。
 */
public record RagDocumentView(
    Long id,
    Long userId,
    Long courseId,
    Long classId,
    String fileName,
    String fileType,
    String fileUrl,
    String status,
    int chunkCount,
    LocalDateTime createdAt,
    String embeddingModel,
    Integer embeddingDim,
    Integer indexVersion,
    Integer lastIndexedChunkIndex,
    String indexStatus,
    String indexError,
    boolean stale
) {
    public RagDocumentView(
        Long id,
        Long userId,
        Long courseId,
        Long classId,
        String fileName,
        String fileType,
        String fileUrl,
        String status,
        int chunkCount,
        LocalDateTime createdAt
    ) {
        this(id, userId, courseId, classId, fileName, fileType, fileUrl, status, chunkCount, createdAt,
            null, null, 1, -1, status, null, false);
    }
}
