package com.example.learning.modules.work.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.work.entity.Assignment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 作业 Mapper。
 */
@Mapper
public interface AssignmentMapper extends BaseMapper<Assignment> {
    @Select("SELECT * FROM assignment WHERE id = #{assignmentId} FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Assignment lockById(@Param("assignmentId") Long assignmentId);

    @Select("SELECT id FROM assignment WHERE course_id = #{courseId} ORDER BY id FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    java.util.List<Long> lockIdsByCourseId(@Param("courseId") Long courseId);

    /**
     * Count visible unsubmitted assignments, including overdue assignments
     */
    @Select("""
        SELECT COUNT(DISTINCT a.id)
          FROM assignment a
          LEFT JOIN submission s ON s.assignment_id = a.id AND s.user_id = #{userId}
         WHERE ((a.class_id IS NOT NULL AND EXISTS (
                   SELECT 1 FROM class_member m
                   WHERE m.class_id = a.class_id AND m.user_id = #{userId}))
               OR (a.class_id IS NULL AND EXISTS (
                   SELECT 1 FROM enroll e
                   WHERE e.course_id = a.course_id AND e.user_id = #{userId})))
           AND s.id IS NULL
        """)
    int countPendingByUserId(@Param("userId") Long userId);

    /**
     * Delete all assignments by course ID
     */
    @Select("DELETE FROM assignment WHERE course_id = #{courseId}")
    void deleteByCourseId(@Param("courseId") Long courseId);

    /**
     * Query pending todos (assignments not submitted yet)
     * Returns data for dashboard todo list
     */
    @Select("""
        SELECT a.id as id,
               a.course_id as courseId,
               a.title as name,
               'assignment' as type,
               TO_CHAR(a.deadline, 'YYYY-MM-DD') as deadline,
               a.deadline AS dueAt,
               false as completed
          FROM assignment a
         WHERE ((a.class_id IS NOT NULL AND EXISTS (
                   SELECT 1 FROM class_member m
                   WHERE m.class_id = a.class_id AND m.user_id = #{userId}))
               OR (a.class_id IS NULL AND EXISTS (
                   SELECT 1 FROM enroll e
                   WHERE e.course_id = a.course_id AND e.user_id = #{userId})))
           AND NOT EXISTS (
                   SELECT 1 FROM submission s
                   WHERE s.assignment_id = a.id AND s.user_id = #{userId}
               )
         ORDER BY a.deadline ASC NULLS LAST, a.id ASC
         LIMIT #{limit}
        """)
    java.util.List<com.example.learning.modules.dashboard.model.DashboardOverviewResponse.TodoData> selectPendingTodos(@Param("userId") Long userId, @Param("limit") int limit);

    /**
     * Check that an assignment is a valid dashboard todo for the current user.
     */
    @Select("""
        SELECT COUNT(*)
          FROM assignment a
         WHERE a.id = #{assignmentId}
           AND ((a.class_id IS NOT NULL AND EXISTS (
                   SELECT 1 FROM class_member m
                   WHERE m.class_id = a.class_id AND m.user_id = #{userId}))
               OR (a.class_id IS NULL AND EXISTS (
                   SELECT 1 FROM enroll e
                   WHERE e.course_id = a.course_id AND e.user_id = #{userId})))
        """)
    int countTodoAccess(@Param("userId") Long userId, @Param("assignmentId") Long assignmentId);

}
