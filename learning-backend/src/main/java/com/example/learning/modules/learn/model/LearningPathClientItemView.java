package com.example.learning.modules.learn.model;

import java.util.List;

/**
 * 学习路径节点（前端渲染用）。
 */
public record LearningPathClientItemView(Long id,
                                        int order,
                                        String name,
                                        String type,
                                        String status,
                                        Integer importance,
                                        String description,
                                        List<Object> prerequisites) {
}
