package com.example.learning.modules.analytics.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.analytics.entity.AiRerankMetric;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AiRerankMetricMapper extends BaseMapper<AiRerankMetric> {

    @Select("""
        SELECT status, COUNT(*) AS count
          FROM ai_rerank_metric
         WHERE teacher_id = #{teacherId}
           AND created_at >= #{from}
         GROUP BY status
        """)
    List<StatusCount> countByStatus(@Param("teacherId") Long teacherId,
                                    @Param("from") LocalDateTime from);

    @Select("""
        SELECT COALESCE(SUM(CASE WHEN adopted = TRUE THEN 1 ELSE 0 END), 0)
          FROM ai_rerank_metric
         WHERE teacher_id = #{teacherId}
           AND created_at >= #{from}
        """)
    Long countAdopted(@Param("teacherId") Long teacherId,
                      @Param("from") LocalDateTime from);

    @Select("""
        SELECT COALESCE(SUM(candidate_count), 0) AS candidate_total,
               COALESCE(SUM(returned_count), 0) AS returned_total,
               COUNT(*) AS total
          FROM ai_rerank_metric
         WHERE teacher_id = #{teacherId}
           AND created_at >= #{from}
        """)
    AggregateTotals aggregateTotals(@Param("teacherId") Long teacherId,
                                    @Param("from") LocalDateTime from);

    @Select("""
        SELECT scene,
               COUNT(*) AS total,
               COALESCE(SUM(CASE WHEN adopted = TRUE THEN 1 ELSE 0 END), 0) AS adopted
          FROM ai_rerank_metric
         WHERE teacher_id = #{teacherId}
           AND created_at >= #{from}
         GROUP BY scene
         ORDER BY total DESC
         LIMIT #{limit}
        """)
    List<SceneStat> topScenes(@Param("teacherId") Long teacherId,
                              @Param("from") LocalDateTime from,
                              @Param("limit") int limit);

    record StatusCount(String status, Long count) {
    }

    record AggregateTotals(Long candidateTotal, Long returnedTotal, Long total) {
    }

    record SceneStat(String scene, Long total, Long adopted) {
    }
}
