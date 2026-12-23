package com.example.learning.modules.quiz.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.quiz.entity.QuizAttempt;
import org.apache.ibatis.annotations.*;

@Mapper
public interface QuizAttemptMapper extends BaseMapper<QuizAttempt> {

    @Insert("""
        INSERT INTO quiz_attempt(quiz_id, user_id, status, started_at)
        VALUES(#{quizId}, #{userId}, #{status}, #{startedAt})
        ON CONFLICT (quiz_id, user_id) DO NOTHING
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertIfAbsent(QuizAttempt attempt);

    /**
     * SECURITY-02 FIX: Select attempt with row-level lock to prevent concurrent submissions
     * @param quizId Quiz ID
     * @param userId User ID
     * @return QuizAttempt with exclusive lock
     */
    @Select("""
        SELECT * FROM quiz_attempt
        WHERE quiz_id = #{quizId} AND user_id = #{userId}
        FOR UPDATE
        """)
    QuizAttempt selectForUpdate(@Param("quizId") Long quizId, @Param("userId") Long userId);

    @Update("""
        UPDATE quiz_attempt
        SET answers = CAST(#{answers} AS jsonb),
            score = #{score},
            status = #{status},
            submitted_at = #{submittedAt}
        WHERE id = #{id} AND status = 'IN_PROGRESS'
        """)
    int updateSubmissionJsonb(QuizAttempt attempt);

    @Update("""
        UPDATE quiz_attempt
        SET score = #{score}, status = 'SUBMITTED', feedback = #{feedback},
            graded_by = #{gradedBy}, graded_at = #{gradedAt}
        WHERE id = #{id} AND status = 'PENDING_REVIEW'
        """)
    int updateGrade(QuizAttempt attempt);

    /**
     * P0-4 FIX: Delete all quiz attempts by course ID for cascade deletion
     */
    @Select("""
        DELETE FROM quiz_attempt
        WHERE quiz_id IN (SELECT id FROM quiz WHERE course_id = #{courseId})
        """)
    void deleteByCourseId(@Param("courseId") Long courseId);
}
