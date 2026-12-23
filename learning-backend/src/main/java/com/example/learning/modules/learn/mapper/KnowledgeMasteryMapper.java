package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.KnowledgeMastery;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 知识点掌握度 Mapper。
 */
@Mapper
public interface KnowledgeMasteryMapper extends BaseMapper<KnowledgeMastery> {

    @Select("""
        SELECT * FROM knowledge_mastery
         WHERE user_id = #{userId}
           AND course_id = #{courseId}
         ORDER BY mastery_score DESC, knowledge_point_id
        """)
    List<KnowledgeMastery> findByUserAndCourse(@Param("userId") Long userId,
                                               @Param("courseId") Long courseId);

    @Select("""
        <script>
        SELECT COALESCE(AVG(mastery_score), 0)
          FROM knowledge_mastery
         WHERE course_id = #{courseId}
           AND user_id IN
           <foreach collection="userIds" item="userId" open="(" separator="," close=")">
             #{userId}
           </foreach>
        </script>
        """)
    Double averageMasteryScoreForUsers(@Param("userIds") Collection<Long> userIds,
                                       @Param("courseId") Long courseId);

    @Select("""
        <script>
        SELECT COALESCE(AVG(mastery_score), 0)
          FROM knowledge_mastery
         WHERE course_id IN
           <foreach collection="courseIds" item="courseId" open="(" separator="," close=")">
             #{courseId}
           </foreach>
           AND user_id IN
           <foreach collection="userIds" item="userId" open="(" separator="," close=")">
             #{userId}
           </foreach>
        </script>
        """)
    Double averageMasteryScoreForUsersByCourses(@Param("userIds") Collection<Long> userIds,
                                                @Param("courseIds") Collection<Long> courseIds);

    /**
     * P0-3 FIX: Atomic increment operation to prevent lost updates
     * Updates mastery scores atomically using database-level operations
     */
    @Update("""
        UPDATE knowledge_mastery
        SET mastery_score = GREATEST(0, LEAST(100, mastery_score + #{deltaScore})),
            study_seconds = GREATEST(0, study_seconds + #{studySecondsIncrement}),
            correct_count = GREATEST(0, correct_count + #{correctIncrement}),
            wrong_count = GREATEST(0, wrong_count + #{wrongIncrement}),
            review_count = GREATEST(0, review_count + #{reviewIncrement}),
            last_source = #{lastSource},
            last_event_at = #{lastEventAt},
            updated_at = #{updatedAt}
        WHERE id = #{id}
        """)
    int incrementCountersAtomic(@Param("id") Long id,
                               @Param("deltaScore") double deltaScore,
                               @Param("studySecondsIncrement") long studySecondsIncrement,
                               @Param("correctIncrement") int correctIncrement,
                               @Param("wrongIncrement") int wrongIncrement,
                               @Param("reviewIncrement") int reviewIncrement,
                               @Param("lastSource") String lastSource,
                               @Param("lastEventAt") LocalDateTime lastEventAt,
                               @Param("updatedAt") LocalDateTime updatedAt);

    /**
     * P0-3 FIX: Insert or update atomically (upsert)
     * Uses ON CONFLICT to handle concurrent inserts
     */
    @Insert("""
        INSERT INTO knowledge_mastery (
            user_id, course_id, section_id, knowledge_point_id,
            mastery_score, study_seconds, correct_count, wrong_count, review_count,
            last_source, last_event_at, created_at, updated_at
        ) VALUES (
            #{userId}, #{courseId}, #{sectionId}, #{knowledgePointId},
            GREATEST(0, LEAST(100, #{deltaScore})),
            GREATEST(0, #{studySecondsIncrement}),
            GREATEST(0, #{correctIncrement}),
            GREATEST(0, #{wrongIncrement}),
            GREATEST(0, #{reviewIncrement}),
            #{lastSource}, #{now}, #{now}, #{now}
        )
        ON CONFLICT (user_id, knowledge_point_id)
        DO UPDATE SET
            mastery_score = GREATEST(0, LEAST(100, knowledge_mastery.mastery_score + EXCLUDED.mastery_score)),
            study_seconds = GREATEST(0, knowledge_mastery.study_seconds + EXCLUDED.study_seconds),
            correct_count = GREATEST(0, knowledge_mastery.correct_count + EXCLUDED.correct_count),
            wrong_count = GREATEST(0, knowledge_mastery.wrong_count + EXCLUDED.wrong_count),
            review_count = GREATEST(0, knowledge_mastery.review_count + EXCLUDED.review_count),
            last_source = EXCLUDED.last_source,
            last_event_at = EXCLUDED.last_event_at,
            updated_at = EXCLUDED.updated_at
        """)
    int upsertAtomic(@Param("userId") Long userId,
                    @Param("courseId") Long courseId,
                    @Param("sectionId") Long sectionId,
                    @Param("knowledgePointId") Long knowledgePointId,
                    @Param("deltaScore") double deltaScore,
                    @Param("studySecondsIncrement") long studySecondsIncrement,
                    @Param("correctIncrement") int correctIncrement,
                    @Param("wrongIncrement") int wrongIncrement,
                    @Param("reviewIncrement") int reviewIncrement,
                    @Param("lastSource") String lastSource,
                    @Param("now") LocalDateTime now);
}
