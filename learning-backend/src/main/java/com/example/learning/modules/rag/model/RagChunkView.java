package com.example.learning.modules.rag.model;

import java.util.Map;

/**
 * RAG 检索结果视图。
 */
public record RagChunkView(
    Long id,
    String source,
    Long courseId,
    Long classId,
    String visibility,
    String content,
    Map<String, Object> meta,
    double distance
) {
}
