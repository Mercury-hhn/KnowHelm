package com.example.learning.modules.learn.model;

import java.util.List;

public record KnowledgeMasteryCourseView(Long courseId,
                                         int totalPoints,
                                         int masteredPoints,
                                         double averageScore,
                                         List<KnowledgeMasteryPointView> points) {
}
