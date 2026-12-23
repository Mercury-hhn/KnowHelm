package com.example.learning.modules.rag.model;

import java.util.List;

/**
 * RAG 文档重建结果视图。
 */
public record RagRebuildResultView(
    int total,
    int succeeded,
    int failed,
    List<Long> failedIds
) {
}
