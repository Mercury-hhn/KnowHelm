package com.example.learning.modules.rag.model;

import java.util.List;

/**
 * RAG 索引状态视图。
 */
public record RagIndexStatusView(
    ChunkStatusView chunks,
    DocumentStatusView documents
) {

    /**
     * 切片维度状态。
     */
    public record ChunkStatusView(
        long total,
        List<VisibilityStatView> byVisibility
    ) {
    }

    /**
     * 按可见性聚合统计。
     */
    public record VisibilityStatView(
        String visibility,
        long count
    ) {
    }

    /**
     * 文档维度状态。
     */
    public record DocumentStatusView(
        long total,
        long ready
    ) {
    }
}
