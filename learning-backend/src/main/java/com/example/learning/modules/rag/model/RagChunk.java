package com.example.learning.modules.rag.model;

import java.util.Map;

/**
 * RAG 切片视图。
 */
public record RagChunk(
    Long id,
    String source,
    Long ownerId,
    Long courseId,
    Long classId,
    String visibility,
    String content,
    Map<String, Object> meta,
    double distance
) {
}
