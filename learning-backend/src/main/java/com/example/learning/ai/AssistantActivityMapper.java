package com.example.learning.ai;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface AssistantActivityMapper extends BaseMapper<AssistantActivity> {

    @Select("""
        SELECT COALESCE(MAX(sequence), 0) + 1
          FROM ai_assistant_activity
         WHERE turn_id = #{turnId}
        """)
    Integer nextSequence(@Param("turnId") Long turnId);

    @Update("""
        UPDATE ai_assistant_activity
           SET status = #{status}, duration_ms = #{durationMs},
               source_count = #{sourceCount}, failure_code = #{failureCode},
               updated_at = #{updatedAt}
         WHERE id = #{id} AND status = 'RUNNING'
        """)
    int finishIfRunning(@Param("id") Long id,
                        @Param("status") String status,
                        @Param("durationMs") Long durationMs,
                        @Param("sourceCount") Integer sourceCount,
                        @Param("failureCode") String failureCode,
                        @Param("updatedAt") LocalDateTime updatedAt);

    @Update("""
        UPDATE ai_assistant_activity
           SET status = 'STOPPED', failure_code = 'ASSISTANT_TURN_STOPPED',
               updated_at = #{updatedAt}
         WHERE turn_id = #{turnId} AND status = 'RUNNING'
        """)
    int stopRunning(@Param("turnId") Long turnId,
                    @Param("updatedAt") LocalDateTime updatedAt);
}
