package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.stats.model.DailyDuration;
import com.example.learning.modules.stats.model.UserMetricValue;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 学习会话 Mapper。
 */
@Mapper
public interface StudySessionMapper extends BaseMapper<StudySession> {

    // Called only while holding the account/session lock in StudySessionService.
    @Update("""
        UPDATE study_session_daily SET duration_seconds = duration_seconds + #{seconds}
        WHERE session_id = #{sessionId} AND stat_date = #{date}
        """)
    int incrementDailySeconds(@Param("sessionId") Long sessionId, @Param("date") LocalDate date,
                              @Param("seconds") int seconds);

    @Insert("""
        INSERT INTO study_session_daily(session_id, stat_date, duration_seconds)
        VALUES(#{sessionId}, #{date}, #{seconds})
        """)
    int insertDailySeconds(@Param("sessionId") Long sessionId, @Param("date") LocalDate date,
                           @Param("seconds") int seconds);

    // Serialize session starts/transitions for one account across application instances.
    // NO KEY UPDATE stays compatible with child-row foreign-key checks.
    @Select("SELECT id FROM users WHERE id = #{userId} FOR NO KEY UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long lockStudyUser(@Param("userId") Long userId);

    @Select("SELECT * FROM study_session WHERE id = #{sessionId} AND user_id = #{userId} FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    StudySession lockSession(@Param("sessionId") Long sessionId, @Param("userId") Long userId);

    @Select("""
        SELECT stat_date AS statDate,
               SUM(
                   GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))
               ) AS totalSeconds
          FROM study_session_daily_stat
         WHERE user_id = #{userId}
           AND stat_date >= CAST(#{start} AS DATE)
           AND status <> 'CANCELLED'
         GROUP BY stat_date
         ORDER BY statDate
        """)
    List<DailyDuration> sumDailyDurationForUser(@Param("userId") Long userId,
                                                @Param("start") LocalDateTime start);

    @Select("""
        <script>
        SELECT stat_date AS statDate,
               SUM(
                   GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))
               ) AS totalSeconds
          FROM study_session_daily_stat
         WHERE user_id = #{userId}
           AND stat_date &gt;= CAST(#{start} AS DATE)
           AND status &lt;&gt; 'CANCELLED'
           AND course_id IN
           <foreach collection="courseIds" item="courseId" open="(" separator="," close=")">
             #{courseId}
           </foreach>
         GROUP BY stat_date
         ORDER BY statDate
        </script>
        """)
    List<DailyDuration> sumDailyDurationForUserByCourses(@Param("userId") Long userId,
                                                         @Param("start") LocalDateTime start,
                                                         @Param("courseIds") Collection<Long> courseIds);

    @Select("""
        <script>
        SELECT stat_date AS statDate,
               SUM(GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))) AS totalSeconds
          FROM study_session_daily_stat
         WHERE status &lt;&gt; 'CANCELLED'
           AND stat_date &gt;= CAST(#{start} AS DATE)
           AND stat_date &lt; CAST(#{end} AS DATE)
           AND course_id IN
           <foreach collection="courseIds" item="courseId" open="(" separator="," close=")">
             #{courseId}
           </foreach>
         GROUP BY stat_date
         ORDER BY statDate
        </script>
        """)
    List<DailyDuration> sumDailyDurationByCourses(@Param("courseIds") Collection<Long> courseIds,
                                                  @Param("start") LocalDateTime start,
                                                  @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT DISTINCT course_id FROM study_session_daily_stat
         WHERE status &lt;&gt; 'CANCELLED' AND duration_seconds &gt; 0
           AND stat_date &gt;= CAST(#{start} AS DATE)
           AND stat_date &lt; CAST(#{end} AS DATE)
           AND course_id IN
           <foreach collection="courseIds" item="courseId" open="(" separator="," close=")">
             #{courseId}
           </foreach>
        </script>
        """)
    List<Long> findActiveCourseIds(@Param("courseIds") Collection<Long> courseIds,
                                   @Param("start") LocalDateTime start,
                                   @Param("end") LocalDateTime end);

    @Select("""
        SELECT SUM(
                   GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))
               ) AS totalSeconds
          FROM study_session
         WHERE user_id = #{userId}
           AND status <> 'CANCELLED'
        """)
    Long sumTotalDurationForUser(@Param("userId") Long userId);

    @Select("""
        <script>
        SELECT user_id AS userId,
               COALESCE(SUM(
                   GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))
               ) / 60.0, 0) AS value
          FROM study_session_daily_stat
         WHERE status &lt;&gt; 'CANCELLED'
           AND stat_date &gt;= CAST(#{start} AS DATE)
           <if test="end != null">
           AND stat_date &lt; CAST(#{end} AS DATE)
           </if>
         GROUP BY user_id
        </script>
        """)
    List<UserMetricValue> sumDurationMinutesByUser(@Param("start") LocalDateTime start,
                                                   @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT user_id AS userId,
               COALESCE(SUM(
                   GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))
               ) / 60.0, 0) AS value
          FROM study_session_daily_stat
         WHERE status &lt;&gt; 'CANCELLED'
           AND course_id = #{courseId}
           AND stat_date &gt;= CAST(#{start} AS DATE)
           <if test="end != null">
           AND stat_date &lt; CAST(#{end} AS DATE)
           </if>
         GROUP BY user_id
        </script>
        """)
    List<UserMetricValue> sumDurationMinutesByCourseUsers(@Param("courseId") Long courseId,
                                                          @Param("start") LocalDateTime start,
                                                          @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT user_id AS userId,
               COALESCE(SUM(
                   GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))
               ) / 60.0, 0) AS value
          FROM study_session_daily_stat
         WHERE status &lt;&gt; 'CANCELLED'
           AND user_id IN
           <foreach collection="userIds" item="userId" open="(" separator="," close=")">
             #{userId}
           </foreach>
           AND stat_date &gt;= CAST(#{start} AS DATE)
           <if test="end != null">
           AND stat_date &lt; CAST(#{end} AS DATE)
           </if>
         GROUP BY user_id
        </script>
        """)
    List<UserMetricValue> sumDurationMinutesByUserIds(@Param("userIds") Collection<Long> userIds,
                                                      @Param("start") LocalDateTime start,
                                                      @Param("end") LocalDateTime end);

    @Select("""
        SELECT COUNT(DISTINCT stat_date)
          FROM study_session_daily_stat
         WHERE user_id = #{userId}
           AND duration_seconds > 0
           AND status <> 'CANCELLED'
           AND stat_date >= CAST(#{start} AS DATE)
           AND stat_date < CAST(#{end} AS DATE)
        """)
    Long countActiveDaysForUserBetween(@Param("userId") Long userId,
                                       @Param("start") LocalDateTime start,
                                       @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT COALESCE(SUM(
                   GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))
               ) / 3600.0, 0)
          FROM study_session
         WHERE user_id = #{userId}
           AND status &lt;&gt; 'CANCELLED'
           <if test="courseId != null">
           AND course_id = #{courseId}
           </if>
        </script>
        """)
    Double sumHoursForUser(@Param("userId") Long userId,
                           @Param("courseId") Long courseId);

    @Select("""
        <script>
        SELECT COALESCE(AVG(user_hours), 0)
          FROM (
                SELECT user_id,
                       COALESCE(SUM(
                           GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))
                       ) / 3600.0, 0) AS user_hours
                  FROM study_session
                 WHERE status &lt;&gt; 'CANCELLED'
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
    Double averageHoursForUsers(@Param("userIds") Collection<Long> userIds,
                                @Param("courseId") Long courseId);

    @Select("""
        <script>
        SELECT COALESCE(AVG(active_days), 0)
          FROM (
                SELECT user_id,
                       COUNT(DISTINCT stat_date) AS active_days
                  FROM study_session_daily_stat
                 WHERE status &lt;&gt; 'CANCELLED'
                   AND duration_seconds &gt; 0
                   AND stat_date &gt;= CAST(#{start} AS DATE)
                   AND stat_date &lt; CAST(#{end} AS DATE)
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
    Double averageActiveDaysForUsersBetween(@Param("userIds") Collection<Long> userIds,
                                            @Param("start") LocalDateTime start,
                                            @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT COALESCE(AVG(user_hours), 0)
          FROM (
                SELECT user_id,
                       COALESCE(SUM(
                           GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))
                       ) / 3600.0, 0) AS user_hours
                  FROM study_session
                 WHERE status &lt;&gt; 'CANCELLED'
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
    Double averageHoursForUsersByCourses(@Param("userIds") Collection<Long> userIds,
                                         @Param("courseIds") Collection<Long> courseIds);

    /**
     * Sum today's study minutes for a user
     */
    @Select("""
        SELECT COALESCE(SUM(GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))) / 60.0, 0)
          FROM study_session_daily_stat
         WHERE user_id = #{userId}
           AND stat_date = CURRENT_DATE
           AND status <> 'CANCELLED'
        """)
    Double sumTodayMinutes(@Param("userId") Long userId);

    /**
     * Sum study minutes for a user on a specific date
     */
    @Select("""
        SELECT COALESCE(SUM(GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))) / 60.0, 0)
          FROM study_session_daily_stat
         WHERE user_id = #{userId}
           AND stat_date = #{date}
           AND status <> 'CANCELLED'
        """)
    Double sumMinutesByDate(@Param("userId") Long userId, @Param("date") LocalDate date);

    /**
     * Sum credited study minutes in a half-open calendar window.
     */
    @Select("""
        SELECT COALESCE(SUM(GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))) / 60.0, 0)
          FROM study_session_daily_stat
         WHERE user_id = #{userId}
           AND status <> 'CANCELLED'
           AND stat_date >= CAST(#{start} AS DATE)
           AND stat_date < CAST(#{end} AS DATE)
        """)
    Double sumMinutesBetween(@Param("userId") Long userId,
                             @Param("start") LocalDateTime start,
                             @Param("end") LocalDateTime end);

    /**
     * Rank a user by credited study minutes in a calendar window.
     * A user without positive credited activity is unranked (null).
     */
    @Select("""
        WITH totals AS (
            SELECT user_id,
                   COALESCE(SUM(GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))), 0) AS total_seconds
              FROM study_session_daily_stat
             WHERE status <> 'CANCELLED'
               AND stat_date >= CAST(#{start} AS DATE)
               AND stat_date < CAST(#{end} AS DATE)
             GROUP BY user_id
        ), current_user_total AS (
            SELECT COALESCE(total_seconds, 0) AS total_seconds
              FROM totals
             WHERE user_id = #{userId}
        )
        SELECT CASE WHEN COALESCE((SELECT total_seconds FROM current_user_total), 0) > 0
                    THEN 1 + COUNT(*) ELSE NULL END
          FROM totals t
         WHERE t.total_seconds > COALESCE((SELECT total_seconds FROM current_user_total), 0)
        """)
    Integer findGlobalRankBetween(@Param("userId") Long userId,
                                  @Param("start") LocalDateTime start,
                                  @Param("end") LocalDateTime end);
}
