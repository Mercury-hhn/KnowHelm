package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.stats.model.CourseCount;
import com.example.learning.modules.stats.model.DailyCount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 选课 Mapper。
 */
@Mapper
public interface EnrollMapper extends BaseMapper<Enroll> {

    @Select("""
        SELECT DATE(created_at) AS stat_date, COUNT(*) AS count
        FROM enroll
        WHERE created_at >= #{start}
        GROUP BY DATE(created_at)
        ORDER BY stat_date
        """)
    List<DailyCount> countDailySince(@Param("start") LocalDateTime start);

    /**
     * 批量统计课程选课人数。
     */
    @Select("""
        <script>
        SELECT course_id AS courseId,
               COUNT(*)   AS count
          FROM enroll
         WHERE course_id IN
           <foreach collection="courseIds" item="courseId" open="(" separator="," close=")">
             #{courseId}
           </foreach>
         GROUP BY course_id
        </script>
        """)
    List<CourseCount> countByCourseIds(@Param("courseIds") Collection<Long> courseIds);

    @Select("""
        SELECT user_id
          FROM enroll
         WHERE course_id = #{courseId}
        """)
    List<Long> listUserIdsByCourseId(@Param("courseId") Long courseId);

    /**
     * Count total enrolled courses for a user
     */
    @Select("""
        SELECT COUNT(*)
          FROM enroll
         WHERE user_id = #{userId}
        """)
    int countByUserId(@Param("userId") Long userId);

    /** All current sections are the denominator; unstarted sections count as zero.
     * A course with no sections has no measurable progress (null).
     */
    @Select("""
        SELECT CAST(FLOOR(AVG(COALESCE(p.progress, 0))) AS INTEGER)
          FROM section s
          LEFT JOIN progress p ON p.section_id = s.id AND p.course_id = s.course_id
                              AND p.user_id = #{userId}
         WHERE s.course_id = #{courseId}
        """)
    Integer calculateProgress(@Param("userId") Long userId, @Param("courseId") Long courseId);

    /** Equal-weight average of enrolled courses that have sections; null if none. */
    @Select("""
        SELECT AVG(course_progress)
          FROM (
                SELECT e.course_id, AVG(COALESCE(p.progress, 0)) AS course_progress
                  FROM enroll e
                  JOIN section s ON s.course_id = e.course_id
                  LEFT JOIN progress p ON p.section_id = s.id AND p.course_id = s.course_id
                                      AND p.user_id = e.user_id
                 WHERE e.user_id = #{userId}
                 GROUP BY e.course_id
               ) progress_by_course
        """)
    Double averageProgressByUser(@Param("userId") Long userId);

    /** Course distribution includes an explicit unavailable bucket for sectionless courses. */
    @Select("""
        SELECT CASE WHEN progress IS NULL THEN '暂无章节'
                    WHEN progress >= 100 THEN '已完成'
                    WHEN progress > 0 THEN '进行中'
                    ELSE '未开始' END AS name,
               COUNT(*) AS value
          FROM (
                SELECT e.course_id,
                       AVG(CASE WHEN s.id IS NOT NULL THEN COALESCE(p.progress, 0) END) AS progress
                  FROM enroll e
                  LEFT JOIN section s ON s.course_id = e.course_id
                  LEFT JOIN progress p ON p.section_id = s.id AND p.course_id = s.course_id
                                      AND p.user_id = e.user_id
                 WHERE e.user_id = #{userId}
                 GROUP BY e.course_id
               ) course_progress
         GROUP BY name
         ORDER BY name
        """)
    java.util.List<com.example.learning.modules.dashboard.model.DashboardOverviewResponse.ChartData.CourseCompletion> countCoursesByStatus(@Param("userId") Long userId);
}
