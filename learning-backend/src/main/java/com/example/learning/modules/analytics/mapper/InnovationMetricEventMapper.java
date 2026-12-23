package com.example.learning.modules.analytics.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.analytics.entity.InnovationMetricEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface InnovationMetricEventMapper extends BaseMapper<InnovationMetricEvent> {

    @Select("""
        <script>
        SELECT COUNT(*)
          FROM innovation_metric_event
         WHERE teacher_id = #{teacherId}
           AND created_at &gt;= #{start}
           AND created_at &lt; #{end}
        </script>
        """)
    Long countEvents(@Param("teacherId") Long teacherId,
                     @Param("start") LocalDateTime start,
                     @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT COUNT(DISTINCT user_id)
          FROM innovation_metric_event
         WHERE teacher_id = #{teacherId}
           AND user_id IS NOT NULL
           AND created_at &gt;= #{start}
           AND created_at &lt; #{end}
        </script>
        """)
    Long countDistinctUsers(@Param("teacherId") Long teacherId,
                            @Param("start") LocalDateTime start,
                            @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT COUNT(DISTINCT course_id)
          FROM innovation_metric_event
         WHERE teacher_id = #{teacherId}
           AND course_id IS NOT NULL
           AND created_at &gt;= #{start}
           AND created_at &lt; #{end}
        </script>
        """)
    Long countDistinctCourses(@Param("teacherId") Long teacherId,
                              @Param("start") LocalDateTime start,
                              @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT DISTINCT user_id
          FROM innovation_metric_event
         WHERE teacher_id = #{teacherId}
           AND user_id IS NOT NULL
           AND created_at &gt;= #{start}
           AND created_at &lt; #{end}
         ORDER BY user_id
        </script>
        """)
    List<Long> listDistinctUserIds(@Param("teacherId") Long teacherId,
                                   @Param("start") LocalDateTime start,
                                   @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT DISTINCT user_id
          FROM innovation_metric_event
         WHERE teacher_id = #{teacherId}
           AND user_id IS NOT NULL
           AND feature_key = #{featureKey}
           AND created_at &gt;= #{start}
           AND created_at &lt; #{end}
         ORDER BY user_id
        </script>
        """)
    List<Long> listDistinctUserIdsByFeature(@Param("teacherId") Long teacherId,
                                            @Param("featureKey") String featureKey,
                                            @Param("start") LocalDateTime start,
                                            @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT DISTINCT user_id
          FROM innovation_metric_event
         WHERE teacher_id = #{teacherId}
           AND user_id IS NOT NULL
           AND course_id = #{courseId}
           AND created_at &gt;= #{start}
           AND created_at &lt; #{end}
         ORDER BY user_id
        </script>
        """)
    List<Long> listDistinctUserIdsByCourse(@Param("teacherId") Long teacherId,
                                           @Param("courseId") Long courseId,
                                           @Param("start") LocalDateTime start,
                                           @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT feature_key AS featureKey,
               event_type AS eventType,
               COUNT(*) AS eventCount,
               COUNT(DISTINCT user_id) AS userCount,
               COUNT(DISTINCT course_id) AS courseCount
          FROM innovation_metric_event
         WHERE teacher_id = #{teacherId}
           AND created_at &gt;= #{start}
           AND created_at &lt; #{end}
         GROUP BY feature_key, event_type
         ORDER BY COUNT(*) DESC, feature_key ASC, event_type ASC
        </script>
        """)
    List<FeatureUsageRow> summarizeByFeature(@Param("teacherId") Long teacherId,
                                             @Param("start") LocalDateTime start,
                                             @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT course_id AS courseId,
               COUNT(*) AS eventCount,
               COUNT(DISTINCT user_id) AS userCount
          FROM innovation_metric_event
         WHERE teacher_id = #{teacherId}
           AND course_id IS NOT NULL
           AND created_at &gt;= #{start}
           AND created_at &lt; #{end}
         GROUP BY course_id
         ORDER BY COUNT(*) DESC, course_id ASC
         LIMIT #{limit}
        </script>
        """)
    List<CourseUsageRow> summarizeByCourse(@Param("teacherId") Long teacherId,
                                           @Param("start") LocalDateTime start,
                                           @Param("end") LocalDateTime end,
                                           @Param("limit") int limit);

    record FeatureUsageRow(String featureKey,
                           String eventType,
                           Long eventCount,
                           Long userCount,
                           Long courseCount) {
    }

    record CourseUsageRow(Long courseId,
                          Long eventCount,
                          Long userCount) {
    }
}
