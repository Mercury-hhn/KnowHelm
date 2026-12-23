package com.example.learning.modules.knowledge.model;

/**
 * 知识图谱关联实体返回行。
 */
public record KnowledgeRelatedEntityView(Long id,
                                        String name,
                                        String type,
                                        String relationType) {
}
