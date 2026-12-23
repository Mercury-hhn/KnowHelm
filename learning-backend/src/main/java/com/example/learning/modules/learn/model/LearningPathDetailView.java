package com.example.learning.modules.learn.model;

import com.example.learning.modules.learn.entity.LearningPath;
import com.example.learning.modules.learn.entity.LearningPathProgress;

import java.util.List;

/**
 * 学习路径详情（含进度）。
 */
public record LearningPathDetailView(LearningPath path,
                                    List<LearningPathProgress> progress,
                                    double completionRate) {
}
