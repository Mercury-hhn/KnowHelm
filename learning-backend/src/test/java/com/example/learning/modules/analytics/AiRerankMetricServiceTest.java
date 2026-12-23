package com.example.learning.modules.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.analytics.entity.AiRerankMetric;
import com.example.learning.modules.analytics.model.AiRerankSummary;
import com.example.learning.modules.analytics.mapper.AiRerankMetricMapper;
import com.example.learning.modules.analytics.service.AiRerankMetricService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@Transactional
class AiRerankMetricServiceTest extends AbstractIntegrationTest {

    @Autowired
    private AiRerankMetricService metricService;

    @Autowired
    private AiRerankMetricMapper metricMapper;

    @BeforeEach
    void cleanTable() {
        metricMapper.delete(new LambdaQueryWrapper<AiRerankMetric>().gt(AiRerankMetric::getId, 0));
    }

    @Test
    void summaryAggregatesMetricsWithinWindow() {
        metricService.recordMetric(2L, "teach:assignments:pending", "success", true, 5, 3);
        metricService.recordMetric(2L, "teach:assignments:pending", "success", false, 4, 2);
        metricService.recordMetric(2L, "teach:activity", "skip", false, 3, 0);
        metricService.recordMetric(2L, "teach:activity", "error", false, 2, 0);

        AiRerankSummary summary = metricService.summary(2L, 7);

        assertThat(summary.total()).isEqualTo(4);
        assertThat(summary.success()).isEqualTo(2);
        assertThat(summary.skip()).isEqualTo(1);
        assertThat(summary.error()).isEqualTo(1);
        assertThat(summary.successRate()).isEqualTo(50.0);
        assertThat(summary.adoptionRate()).isEqualTo(25.0);
        assertThat(summary.averageCandidates()).isEqualTo(3.5);
        assertThat(summary.averageReturned()).isEqualTo(1.25);
        assertThat(summary.scenes())
            .extracting(AiRerankSummary.SceneStat::scene)
            .containsExactlyInAnyOrder("teach:assignments:pending", "teach:activity");
    }
}
