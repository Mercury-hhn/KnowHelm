package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.LearningPathProposal;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface LearningPathProposalMapper extends BaseMapper<LearningPathProposal> {

    @Insert("""
        INSERT INTO learning_path_proposal (
            user_id, course_id, path_id, base_version, status, summary,
            diff_json, evidence_json, created_at, reviewed_at
        ) VALUES (
            #{userId}, #{courseId}, #{pathId}, #{baseVersion}, #{status}, #{summary},
            CAST(#{diffJson} AS jsonb), CAST(#{evidenceJson} AS jsonb), #{createdAt}, #{reviewedAt}
        )
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertProposal(LearningPathProposal proposal);

    @Select("""
        SELECT *
          FROM learning_path_proposal
         WHERE user_id = #{userId}
           AND (#{courseId} IS NULL OR course_id = #{courseId})
         ORDER BY created_at DESC, id DESC
         LIMIT 20
        """)
    List<LearningPathProposal> findByUserAndCourse(@Param("userId") Long userId,
                                                   @Param("courseId") Long courseId);

    @Select("""
        SELECT *
          FROM learning_path_proposal
         WHERE id = #{id} AND user_id = #{userId}
         FOR UPDATE
        """)
    LearningPathProposal lockOwned(@Param("id") Long id, @Param("userId") Long userId);

    @Update("""
        UPDATE learning_path_proposal
           SET status = #{status},
               reviewed_at = #{reviewedAt}
         WHERE id = #{id} AND user_id = #{userId}
        """)
    int updateStatus(@Param("id") Long id,
                     @Param("userId") Long userId,
                     @Param("status") String status,
                     @Param("reviewedAt") LocalDateTime reviewedAt);
}
