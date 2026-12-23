package com.example.learning.modules.course.model;

import java.time.LocalDateTime;

/**
 * 课程资源返回视图（教师端资源列表/课程详情复用）。
 */
public record CourseResourceView(Long id,
                                Long courseId,
                                Long sectionId,
                                String type,
                                String typeLabel,
                                String url,
                                Long size,
                                LocalDateTime createdAt,
                                String name,
                                String knowledgeStatus,
                                Integer knowledgeChunkCount,
                                String knowledgeAssetKinds) {
}
