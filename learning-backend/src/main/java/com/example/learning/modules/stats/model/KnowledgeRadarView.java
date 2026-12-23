package com.example.learning.modules.stats.model;

import java.util.List;

/**
 * 知识点雷达图视图。
 */
public record KnowledgeRadarView(
    List<String> labels,
    List<Integer> userData,
    List<Integer> avgData
) {
}
