package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.LearningPathProgress;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 学习路径进度 Mapper。
 */
@Mapper
public interface LearningPathProgressMapper extends BaseMapper<LearningPathProgress> {

    /** Explicit compare-and-set: does not depend on the global optimistic-lock plugin. */
    @Update("""
        UPDATE learning_path_progress
           SET status = #{status},
               score = COALESCE(#{score}, score),
               completed_at = #{completedAt},
               version = version + 1
         WHERE id = #{id}
           AND path_id = #{pathId}
           AND section_id = #{sectionId}
           AND version = #{version}
        """)
    int updateProgressIfVersionMatches(LearningPathProgress progress);

    @Select("""
        SELECT * FROM learning_path_progress
         WHERE path_id = #{pathId}
         ORDER BY id
        """)
    List<LearningPathProgress> findByPath(@Param("pathId") Long pathId);

    @Select("""
        SELECT COUNT(*) FROM learning_path_progress
         WHERE path_id = #{pathId}
           AND status = 'COMPLETED'
        """)
    int countCompletedByPath(@Param("pathId") Long pathId);
}
