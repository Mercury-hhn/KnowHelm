package com.example.learning.modules.learn.model;

import java.time.LocalDateTime;

public record KnowledgeMasteryPointView(Long knowledgePointId,
                                        Long sectionId,
                                        String sectionTitle,
                                        String name,
                                        String description,
                                        Integer difficulty,
                                        Integer estimatedMinutes,
                                        double masteryScore,
                                        long studySeconds,
                                        int correctCount,
                                        int wrongCount,
                                        int reviewCount,
                                        String level,
                                        LocalDateTime updatedAt) {
}
