package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.stats.model.CourseCount;
import com.example.learning.modules.stats.model.DailyAverage;
import com.example.learning.modules.stats.model.DailyCount;
import com.example.learning.modules.stats.model.UserMetricValue;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 学习进度 Mapper。
 */
@Mapper
public interface ProgressMapper extends BaseMapper<Progress> {

    @Select("""
        SELECT DATE(last_learn_at) AS statDate,
               AVG(progress)      AS avgValue
          FROM progress
         WHERE user_id = #{userId}
           AND last_learn_at >= #{start}
           AND progress IS NOT NULL
         GROUP BY DATE(last_learn_at)
         ORDER BY statDate
        """)
    List<DailyAverage> averageProgressDailyForUser(@Param("userId") Long userId,
                                                   @Param("start") LocalDateTime start);

    @Select("""
        <script>
        SELECT DATE(last_learn_at) AS statDate,
               AVG(progress)      AS avgValue
          FROM progress
         WHERE course_id IN
           <foreach collection="courseIds" item="courseId" open="(" separator="," close=")">
             #{courseId}
           </foreach>
           AND last_learn_at >= #{start}
           AND progress IS NOT NULL
         GROUP BY DATE(last_learn_at)
         ORDER BY statDate
        </script>
        """)
    List<DailyAverage> averageProgressDailyForCourses(@Param("courseIds") Collection<Long> courseIds,
                                                      @Param("start") LocalDateTime start);

    @Select("""
        SELECT DATE(last_learn_at) AS statDate,
               COUNT(*)           AS count
          FROM progress
         WHERE user_id = #{userId}
           AND last_learn_at >= #{start}
          GROUP BY DATE(last_learn_at)
          ORDER BY statDate
        """)
    List<DailyCount> countDailySessionsForUser(@Param("userId") Long userId,
                                               @Param("start") LocalDateTime start);

    /**
     * 批量统计课程完成数（按 progress=100 的记录计数）。
     */
    @Select("""
        <script>
        SELECT course_id AS courseId,
               COUNT(*)   AS count
          FROM progress
         WHERE progress = 100
           AND course_id IN
           <foreach collection="courseIds" item="courseId" open="(" separator="," close=")">
             #{courseId}
           </foreach>
         GROUP BY course_id
        </script>
        """)
    List<CourseCount> countFinishedByCourseIds(@Param("courseIds") Collection<Long> courseIds);

    @Select("""
        <script>
        SELECT user_id AS userId,
               AVG(progress) AS value
          FROM progress
         WHERE progress IS NOT NULL
           AND last_learn_at &gt;= #{start}
           <if test="end != null">
           AND last_learn_at &lt; #{end}
           </if>
         GROUP BY user_id
        </script>
        """)
    List<UserMetricValue> averageProgressByUser(@Param("start") LocalDateTime start,
                                                @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT user_id AS userId,
               AVG(progress) AS value
          FROM progress
         WHERE progress IS NOT NULL
           AND course_id = #{courseId}
           AND last_learn_at &gt;= #{start}
           <if test="end != null">
           AND last_learn_at &lt; #{end}
           </if>
         GROUP BY user_id
        </script>
        """)
    List<UserMetricValue> averageProgressByCourseUsers(@Param("courseId") Long courseId,
                                                       @Param("start") LocalDateTime start,
                                                       @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT user_id AS userId,
               AVG(progress) AS value
          FROM progress
         WHERE progress IS NOT NULL
           AND user_id IN
           <foreach collection="userIds" item="userId" open="(" separator="," close=")">
             #{userId}
           </foreach>
           AND last_learn_at &gt;= #{start}
           <if test="end != null">
           AND last_learn_at &lt; #{end}
           </if>
         GROUP BY user_id
        </script>
        """)
    List<UserMetricValue> averageProgressByUserIds(@Param("userIds") Collection<Long> userIds,
                                                   @Param("start") LocalDateTime start,
                                                   @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT COALESCE(AVG(progress), 0)
          FROM progress
         WHERE user_id = #{userId}
           AND progress IS NOT NULL
           <if test="courseId != null">
           AND course_id = #{courseId}
           </if>
        </script>
        """)
    Double averageProgressForUser(@Param("userId") Long userId,
                                  @Param("courseId") Long courseId);

    @Select("""
        <script>
        SELECT COALESCE(AVG(progress), 0)
          FROM progress
         WHERE progress IS NOT NULL
           <if test="courseId != null">
           AND course_id = #{courseId}
           </if>
           <if test="userIds != null and userIds.size() &gt; 0">
           AND user_id IN
           <foreach collection="userIds" item="userId" open="(" separator="," close=")">
             #{userId}
           </foreach>
           </if>
        </script>
        """)
    Double averageProgressForUsers(@Param("userIds") Collection<Long> userIds,
                                   @Param("courseId") Long courseId);

    @Select("""
        <script>
        SELECT COUNT(*)
          FROM progress
         WHERE user_id = #{userId}
           <if test="courseId != null">
           AND course_id = #{courseId}
           </if>
        </script>
        """)
    Long countTrackedRecords(@Param("userId") Long userId,
                             @Param("courseId") Long courseId);

    @Select("""
        <script>
        SELECT COUNT(*)
          FROM progress
         WHERE user_id = #{userId}
           AND progress &gt;= 100
           <if test="courseId != null">
           AND course_id = #{courseId}
           </if>
        </script>
        """)
    Long countCompletedRecords(@Param("userId") Long userId,
                               @Param("courseId") Long courseId);

    @Select("""
        <script>
        SELECT COALESCE(AVG(user_completion), 0)
          FROM (
                SELECT user_id,
                       CASE
                           WHEN COUNT(*) = 0 THEN 0
                           ELSE SUM(CASE WHEN progress &gt;= 100 THEN 1 ELSE 0 END) * 100.0 / COUNT(*)
                       END AS user_completion
                  FROM progress
                 WHERE progress IS NOT NULL
                   <if test="courseId != null">
                   AND course_id = #{courseId}
                   </if>
                   <if test="userIds != null and userIds.size() &gt; 0">
                   AND user_id IN
                   <foreach collection="userIds" item="userId" open="(" separator="," close=")">
                     #{userId}
                   </foreach>
                   </if>
                 GROUP BY user_id
               ) t
        </script>
        """)
    Double averageCompletionRateForUsers(@Param("userIds") Collection<Long> userIds,
                                         @Param("courseId") Long courseId);

    @Select("""
        <script>
        SELECT COALESCE(AVG(user_completion), 0)
          FROM (
                SELECT user_id,
                       CASE
                           WHEN COUNT(*) = 0 THEN 0
                           ELSE SUM(CASE WHEN progress &gt;= 100 THEN 1 ELSE 0 END) * 100.0 / COUNT(*)
                       END AS user_completion
                  FROM progress
                 WHERE progress IS NOT NULL
                   AND course_id IN
                   <foreach collection="courseIds" item="courseId" open="(" separator="," close=")">
                     #{courseId}
                   </foreach>
                   AND user_id IN
                   <foreach collection="userIds" item="userId" open="(" separator="," close=")">
                     #{userId}
                   </foreach>
                 GROUP BY user_id
               ) t
        </script>
        """)
    Double averageCompletionRateForUsersByCourses(@Param("userIds") Collection<Long> userIds,
                                                  @Param("courseIds") Collection<Long> courseIds);
}
