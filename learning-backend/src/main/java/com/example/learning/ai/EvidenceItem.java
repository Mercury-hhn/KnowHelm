package com.example.learning.ai;

import java.util.List;

/**
 * 结构化证据项：用于助手、播客、题目解析等场景返回可追溯来源（含讲义源配图引用）。
 */
public record EvidenceItem(String type,
                           Long sourceId,
                           String title,
                           String snippet,
                           String source,
                           Long courseId,
                           Long sectionId,
                           Long resourceId,
                           Long documentId,
                           Boolean valid,
                           String invalidReason,
                           String evidenceId,
                           Integer pageNumber,
                           Integer timestampSeconds,
                           List<FigureRef> figures) {

    public record FigureRef(Long id, Integer pageNumber, String caption, String imageUrl) {}

    public EvidenceItem(String type,
                        Long sourceId,
                        String title,
                        String snippet,
                        String source,
                        Long courseId,
                        Long sectionId,
                        Long resourceId,
                        Long documentId) {
        this(type, sourceId, title, snippet, source, courseId, sectionId, resourceId, documentId,
            null, null, null, null, null, List.of());
    }

    public EvidenceItem(String type,
                        Long sourceId,
                        String title,
                        String snippet,
                        String source,
                        Long courseId,
                        Long sectionId,
                        Long resourceId,
                        Long documentId,
                        Boolean valid,
                        String invalidReason) {
        this(type, sourceId, title, snippet, source, courseId, sectionId, resourceId, documentId,
            valid, invalidReason, null, null, null, List.of());
    }

    public EvidenceItem(String type,
                        Long sourceId,
                        String title,
                        String snippet,
                        String source,
                        Long courseId,
                        Long sectionId,
                        Long resourceId,
                        Long documentId,
                        Boolean valid,
                        String invalidReason,
                        String evidenceId) {
        this(type, sourceId, title, snippet, source, courseId, sectionId, resourceId, documentId,
            valid, invalidReason, evidenceId, null, null, List.of());
    }

    public EvidenceItem(String type,
                        Long sourceId,
                        String title,
                        String snippet,
                        String source,
                        Long courseId,
                        Long sectionId,
                        Long resourceId,
                        Long documentId,
                        Boolean valid,
                        String invalidReason,
                        String evidenceId,
                        Integer pageNumber,
                        Integer timestampSeconds) {
        this(type, sourceId, title, snippet, source, courseId, sectionId, resourceId, documentId,
            valid, invalidReason, evidenceId, pageNumber, timestampSeconds, List.of());
    }
}
