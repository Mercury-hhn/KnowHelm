package com.example.learning.modules.knowledge.model;

/**
 * 知识图谱语义搜索返回行。
 */
public record KnowledgeEntitySearchView(Long id,
                                       String name,
                                       String type,
                                       String description,
                                       Integer importance,
                                       Long sectionId,
                                       Long resourceId) {
}
