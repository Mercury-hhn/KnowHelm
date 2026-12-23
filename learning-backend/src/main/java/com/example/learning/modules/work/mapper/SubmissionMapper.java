package com.example.learning.modules.work.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.stats.model.DailyCount;
import com.example.learning.modules.stats.model.UserMetricValue;
import com.example.learning.modules.work.entity.Submission;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 作业提交 Mapper。
 */
@Mapper
public interface SubmissionMapper extends BaseMapper<Submission> {

    @Select("SELECT * FROM submission WHERE assignment_id = #{assignmentId} AND user_id = #{userId} FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Submission lockOwned(@Param("assignmentId") Long assignmentId, @Param("userId") Long userId);

    @Select("SELECT * FROM submission WHERE id = #{submissionId} FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Submission lockById(@Param("submissionId") Long submissionId);

    // Allocations and results refer to the current submission contents. Keep those
    // contents immutable even after a task closes, so historical reviews stay valid.
    @Select("""
        SELECT EXISTS (SELECT 1 FROM peer_review_assignment WHERE submission_id = #{submissionId})
            OR EXISTS (SELECT 1 FROM peer_review_result WHERE submission_id = #{submissionId})
        """)
    boolean hasPeerReviewReferences(@Param("submissionId") Long submissionId);

    @Update("""
        UPDATE submission SET content = #{content}, attachment = #{attachment},
            score = NULL, ai_comment = NULL, graded_at = NULL WHERE id = #{id}
        """)
    int updateSubmission(Submission submission);

    @Update("""
        UPDATE submission SET score = #{score}, ai_comment = #{aiComment},
            graded_at = #{gradedAt} WHERE id = #{id}
        """)
    int updateGrade(Submission submission);

    @Select("""
        SELECT DATE(created_at) AS stat_date, COUNT(*) AS count
        FROM submission
        WHERE created_at >= #{start}
        GROUP BY DATE(created_at)
        ORDER BY stat_date
        """)
    List<DailyCount> countSubmittedDailySince(@Param("start") LocalDateTime start);

    @Select("""
        SELECT DATE(graded_at) AS stat_date, COUNT(*) AS count
        FROM submission
        WHERE graded_at IS NOT NULL AND graded_at >= #{start}
        GROUP BY DATE(graded_at)
        ORDER BY stat_date
        """)
    List<DailyCount> countGradedDailySince(@Param("start") LocalDateTime start);

    @Select("""
        <script>
        SELECT s.user_id AS userId,
               AVG(s.score) AS value
          FROM submission s
         WHERE s.score IS NOT NULL
           AND COALESCE(s.graded_at, s.created_at) &gt;= #{start}
           <if test="end != null">
           AND COALESCE(s.graded_at, s.created_at) &lt; #{end}
           </if>
         GROUP BY s.user_id
        </script>
        """)
    List<UserMetricValue> averageScoreByUser(@Param("start") LocalDateTime start,
                                             @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT s.user_id AS userId,
               AVG(s.score) AS value
          FROM submission s
          JOIN assignment a ON a.id = s.assignment_id
         WHERE s.score IS NOT NULL
           AND a.course_id = #{courseId}
           AND COALESCE(s.graded_at, s.created_at) &gt;= #{start}
           <if test="end != null">
           AND COALESCE(s.graded_at, s.created_at) &lt; #{end}
           </if>
         GROUP BY s.user_id
        </script>
        """)
    List<UserMetricValue> averageScoreByCourseUsers(@Param("courseId") Long courseId,
                                                    @Param("start") LocalDateTime start,
                                                    @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT s.user_id AS userId,
               AVG(s.score) AS value
          FROM submission s
          JOIN assignment a ON a.id = s.assignment_id
         WHERE s.score IS NOT NULL
           AND a.class_id = #{classId}
           AND COALESCE(s.graded_at, s.created_at) &gt;= #{start}
           <if test="end != null">
           AND COALESCE(s.graded_at, s.created_at) &lt; #{end}
           </if>
         GROUP BY s.user_id
        </script>
        """)
    List<UserMetricValue> averageScoreByClassUsers(@Param("classId") Long classId,
                                                   @Param("start") LocalDateTime start,
                                                   @Param("end") LocalDateTime end);

    @Select("""
        <script>
        SELECT COALESCE(AVG(s.score), 0)
          FROM submission s
          JOIN assignment a ON a.id = s.assignment_id
         WHERE s.user_id = #{userId}
           AND s.score IS NOT NULL
           <if test="courseId != null">
           AND a.course_id = #{courseId}
           </if>
        </script>
        """)
    Double averageScoreForUser(@Param("userId") Long userId,
                               @Param("courseId") Long courseId);

    @Select("""
        <script>
        SELECT COALESCE(AVG(s.score), 0)
          FROM submission s
          JOIN assignment a ON a.id = s.assignment_id
         WHERE s.score IS NOT NULL
           <if test="courseId != null">
           AND a.course_id = #{courseId}
           </if>
           <if test="classId != null">
           AND a.class_id = #{classId}
           </if>
           <if test="userIds != null and userIds.size() &gt; 0">
           AND s.user_id IN
           <foreach collection="userIds" item="userId" open="(" separator="," close=")">
             #{userId}
           </foreach>
           </if>
        </script>
        """)
    Double averageScoreForUsers(@Param("userIds") Collection<Long> userIds,
                                @Param("courseId") Long courseId,
                                @Param("classId") Long classId);

    @Select("""
        <script>
        SELECT COALESCE(AVG(s.score), 0)
          FROM submission s
          JOIN assignment a ON a.id = s.assignment_id
         WHERE s.score IS NOT NULL
           AND a.course_id IN
           <foreach collection="courseIds" item="courseId" open="(" separator="," close=")">
             #{courseId}
           </foreach>
           AND s.user_id IN
           <foreach collection="userIds" item="userId" open="(" separator="," close=")">
             #{userId}
           </foreach>
        </script>
        """)
    Double averageScoreForUsersByCourses(@Param("userIds") Collection<Long> userIds,
                                         @Param("courseIds") Collection<Long> courseIds);

    /**
     * P0-4 FIX: Delete all submissions by course ID for cascade deletion
     */
    @Select("""
        DELETE FROM submission
        WHERE assignment_id IN (SELECT id FROM assignment WHERE course_id = #{courseId})
        """)
    void deleteByCourseId(@Param("courseId") Long courseId);
}
