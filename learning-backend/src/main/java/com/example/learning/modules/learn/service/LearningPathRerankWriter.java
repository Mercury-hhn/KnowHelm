package com.example.learning.modules.learn.service;

import com.example.learning.modules.learn.entity.LearningPath;
import com.example.learning.modules.learn.entity.LearningPathProgress;
import com.example.learning.modules.learn.mapper.LearningPathMapper;
import com.example.learning.modules.learn.mapper.LearningPathProgressMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class LearningPathRerankWriter {
    private final LearningPathMapper pathMapper;
    private final LearningPathProgressMapper progressMapper;
    private final ObjectMapper objectMapper;

    /** The expensive computation runs outside this short, independent transaction. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean persist(LearningPath baseline, List<LearningPathService.PathNode> nodes,
                           String reason, Double confidence) throws JsonProcessingException {
        LearningPath current = pathMapper.findByIdForUpdate(baseline.getId());
        if (current == null || !"ACTIVE".equals(current.getStatus())
            || !"AI_RECOMMENDED".equals(current.getPathType())
            || !Objects.equals(current.getUserId(), baseline.getUserId())
            || !Objects.equals(current.getCourseId(), baseline.getCourseId())
            || !objectMapper.readTree(current.getPathData()).equals(objectMapper.readTree(baseline.getPathData()))) {
            return false;
        }
        Map<Long, String> statuses = new HashMap<>();
        for (LearningPathProgress progress : progressMapper.findByPath(current.getId())) {
            if (progress.getSectionId() != null) {
                statuses.put(progress.getSectionId(), progress.getStatus());
            }
        }
        for (LearningPathService.PathNode node : nodes) {
            if (statuses.containsKey(node.sectionId)) {
                node.completed = "COMPLETED".equals(statuses.get(node.sectionId));
            }
        }
        // Only enrichment columns change; lifecycle and counters remain authoritative.
        return pathMapper.updateAiRerank(current.getId(), baseline.getPathData(),
            objectMapper.writeValueAsString(nodes), reason, confidence) == 1;
    }
}
