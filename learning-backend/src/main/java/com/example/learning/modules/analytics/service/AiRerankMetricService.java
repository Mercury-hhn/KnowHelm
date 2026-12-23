package com.example.learning.modules.analytics.service;

import com.example.learning.modules.analytics.entity.AiRerankMetric;
import com.example.learning.modules.analytics.mapper.AiRerankMetricMapper;
import com.example.learning.modules.analytics.model.AiRerankSummary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiRerankMetricService {

    private final AiRerankMetricMapper metricMapper;

    /**
     * 落地一次重排调用的统计信息，包含灰度场景、执行状态以及候选/返回数量，方便后续质量分析。
     */
    public void recordMetric(Long teacherId,
                             String scene,
                             String status,
                             boolean adopted,
                             int candidateCount,
                             int returnedCount) {
        if (teacherId == null || scene == null || status == null) {
            return;
        }
        AiRerankMetric metric = new AiRerankMetric();
        metric.setTeacherId(teacherId);
        metric.setScene(scene);
        metric.setStatus(status);
        metric.setAdopted(adopted);
        metric.setCandidateCount(candidateCount);
        metric.setReturnedCount(returnedCount);
        metric.setCreatedAt(LocalDateTime.now());
        try {
            metricMapper.insert(metric);
        } catch (Exception ex) {
            log.warn("[AI][RERANK] failed to record metric | teacher={} scene={} status={}", teacherId, scene, status, ex);
        }
    }

    /**
     * 汇总指定教师在时间窗口内的重排表现，返回请求频次、成功率、采纳率与 top 场景等摘要指标。
     */
    public AiRerankSummary summary(Long teacherId, int days) {
        if (teacherId == null) {
            return AiRerankSummary.empty();
        }
        int window = Math.max(1, Math.min(days, 90));
        LocalDateTime from = LocalDate.now().minusDays(window - 1L).atStartOfDay();

        List<AiRerankMetricMapper.StatusCount> statusCounts = metricMapper.countByStatus(teacherId, from);
        Map<String, Long> countMap = new java.util.HashMap<>();
        if (!CollectionUtils.isEmpty(statusCounts)) {
            statusCounts.forEach(item -> countMap.put(item.status(), item.count() == null ? 0L : item.count()));
        }
        long total = countMap.values().stream().filter(Objects::nonNull).mapToLong(Long::longValue).sum();
        long success = countMap.getOrDefault("success", 0L);
        long skip = countMap.getOrDefault("skip", 0L);
        long error = total - success - skip;
        Long adoptedCount = metricMapper.countAdopted(teacherId, from);
        AiRerankMetricMapper.AggregateTotals totals = metricMapper.aggregateTotals(teacherId, from);
        double averageCandidates = 0d;
        double averageReturned = 0d;
        if (totals != null && totals.total() != null && totals.total() > 0) {
            averageCandidates = safeDivide(totals.candidateTotal(), totals.total());
            averageReturned = safeDivide(totals.returnedTotal(), totals.total());
        }
        double successRate = total > 0 ? round(success * 100d / total, 1) : 0d;
        double adoptionRate = total > 0 && adoptedCount != null ? round(adoptedCount * 100d / total, 1) : 0d;

        List<AiRerankMetricMapper.SceneStat> scenesRaw = metricMapper.topScenes(teacherId, from, 5);
        List<AiRerankSummary.SceneStat> scenes = scenesRaw.stream()
            .map(item -> new AiRerankSummary.SceneStat(item.scene(), defaultZero(item.total()), defaultZero(item.adopted())))
            .toList();

        return new AiRerankSummary(
            total,
            success,
            skip,
            error,
            successRate,
            adoptionRate,
            round(averageCandidates, 2),
            round(averageReturned, 2),
            scenes
        );
    }

    private double safeDivide(Long numerator, Long denominator) {
        if (numerator == null || denominator == null || denominator == 0) {
            return 0d;
        }
        return numerator.doubleValue() / denominator.doubleValue();
    }

    private double round(double value, int scale) {
        double factor = Math.pow(10, scale);
        return Math.round(value * factor) / factor;
    }

    private long defaultZero(Long value) {
        return value == null ? 0L : value;
    }
}
