package com.example.learning.modules.rag.model;

import java.time.LocalDateTime;

public record KnowledgeAssetView(
    Long id,
    Long ownerId,
    Long courseId,
    Long classId,
    Long sectionId,
    Long resourceId,
    Long podcastId,
    String assetKind,
    String title,
    String contentType,
    String sourceUrl,
    String visibility,
    String status,
    int chunkCount,
    LocalDateTime updatedAt,
    String textPreview
) {
}
