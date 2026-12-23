package com.example.learning.modules.peer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.peer.entity.PeerReviewTask;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PeerReviewTaskMapper extends BaseMapper<PeerReviewTask> {

    @Select("SELECT id FROM assignment WHERE id = #{assignmentId} FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long lockAssignmentRow(@Param("assignmentId") Long assignmentId);

    @Select("SELECT * FROM peer_review_task WHERE id = #{taskId} FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    PeerReviewTask lockTaskRow(@Param("taskId") Long taskId);

    /**
     * P0-4 FIX: Delete all peer review tasks by course ID for cascade deletion
     */
    @Delete("""
        DELETE FROM peer_review_task
        WHERE assignment_id IN (SELECT id FROM assignment WHERE course_id = #{courseId})
        """)
    void deleteByCourseId(@Param("courseId") Long courseId);
}
