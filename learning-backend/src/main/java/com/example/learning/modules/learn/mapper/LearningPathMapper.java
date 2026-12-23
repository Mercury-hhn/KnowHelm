package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.LearningPath;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 学习路径 Mapper。
 */
@Mapper
public interface LearningPathMapper extends BaseMapper<LearningPath> {

    @Insert("""
        INSERT INTO learning_path (
            user_id,
            course_id,
            path_type,
            path_data,
            total_points,
            completed_points,
            ai_reason,
            ai_confidence,
            status,
            started_at,
            completed_at,
            created_at,
            updated_at
        ) VALUES (
            #{userId},
            #{courseId},
            #{pathType},
            CAST(#{pathData} AS jsonb),
            #{totalPoints},
            #{completedPoints},
            #{aiReason},
            #{aiConfidence},
            #{status},
            #{startedAt},
            #{completedAt},
            #{createdAt},
            #{updatedAt}
        )
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertPath(LearningPath path);

    @Select("""
        SELECT *
          FROM (
            SELECT DISTINCT ON (course_id) *
              FROM learning_path
             WHERE user_id = #{userId}
               AND status = 'ACTIVE'
             ORDER BY course_id, updated_at DESC, id DESC
          ) latest
         ORDER BY updated_at DESC, id DESC
        """)
    List<LearningPath> findActiveByUser(@Param("userId") Long userId);

    @Select("""
        SELECT * FROM learning_path
         WHERE user_id = #{userId}
           AND course_id = #{courseId}
           AND status = 'ACTIVE'
         ORDER BY updated_at DESC
          LIMIT 1
        """)
    LearningPath findByUserAndCourse(@Param("userId") Long userId, @Param("courseId") Long courseId);

    @Update("""
        UPDATE learning_path
           SET status = 'ABANDONED',
               updated_at = NOW()
         WHERE user_id = #{userId}
           AND course_id = #{courseId}
           AND status = 'ACTIVE'
        """)
    int abandonActiveByUserAndCourse(@Param("userId") Long userId, @Param("courseId") Long courseId);

    @Update("""
        UPDATE learning_path
           SET path_type = #{pathType},
               path_data = CAST(#{pathData} AS jsonb),
               total_points = #{totalPoints},
               updated_at = #{updatedAt}
         WHERE id = #{id}
        """)
    int updateNodesJsonb(LearningPath path);

    @Update("""
        UPDATE learning_path
           SET path_type = #{pathType},
               path_data = CAST(#{pathData} AS jsonb),
               total_points = #{totalPoints},
               version = COALESCE(version, 1) + 1,
               updated_at = #{updatedAt}
         WHERE id = #{id}
           AND COALESCE(version, 1) = #{expectedVersion}
        """)
    int updateNodesWithVersion(@Param("id") Long id,
                               @Param("expectedVersion") int expectedVersion,
                               @Param("pathType") String pathType,
                               @Param("pathData") String pathData,
                               @Param("totalPoints") Integer totalPoints,
                               @Param("updatedAt") java.time.LocalDateTime updatedAt);

    @Update("""
        UPDATE learning_path
           SET completed_points = #{completedPoints},
               status = #{status},
               completed_at = #{completedAt},
               updated_at = #{updatedAt}
         WHERE id = #{id}
        """)
    int updateProgressStats(LearningPath path);

    @Select("SELECT * FROM learning_path WHERE id = #{id} FOR UPDATE")
    LearningPath findByIdForUpdate(@Param("id") Long id);

    @Update("""
        UPDATE learning_path
           SET path_data = CAST(#{pathData} AS jsonb),
               ai_reason = #{reason},
               ai_confidence = #{confidence},
               updated_at = NOW()
         WHERE id = #{id}
           AND status = 'ACTIVE'
           AND path_type = 'AI_RECOMMENDED'
           AND path_data = CAST(#{originalData} AS jsonb)
        """)
    int updateAiRerank(@Param("id") Long id, @Param("originalData") String originalData,
                      @Param("pathData") String pathData, @Param("reason") String reason,
                      @Param("confidence") Double confidence);

    /**
     * P0-4 FIX: Delete all learning paths by course ID for cascade deletion
     */
    @Select("DELETE FROM learning_path WHERE course_id = #{courseId}")
    void deleteByCourseId(@Param("courseId") Long courseId);
}
