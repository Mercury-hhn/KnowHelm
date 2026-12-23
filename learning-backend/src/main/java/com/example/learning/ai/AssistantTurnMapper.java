package com.example.learning.ai;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AssistantTurnMapper extends BaseMapper<AssistantTurn> {

    @Select("""
        SELECT *
          FROM ai_assistant_turn
         WHERE session_id = #{sessionId} AND request_id = #{requestId}
         LIMIT 1
        """)
    AssistantTurn findBySessionRequest(@Param("sessionId") Long sessionId,
                                       @Param("requestId") String requestId);

    @Select("""
        SELECT *
          FROM ai_assistant_turn
         WHERE session_id = #{sessionId} AND status = 'RUNNING'
         ORDER BY created_at DESC, id DESC
         LIMIT 1
        """)
    AssistantTurn findLatestRunningBySession(@Param("sessionId") Long sessionId);

    @Select("""
        SELECT t.*
          FROM ai_assistant_turn t
          JOIN ai_assistant_session s ON s.id = t.session_id
         WHERE s.user_id = #{userId}
           AND s.deleted_at IS NULL
           AND (#{courseId} IS NULL OR s.course_id = #{courseId})
           AND t.created_at >= #{since}
         ORDER BY t.created_at DESC, t.id DESC
         LIMIT 50
        """)
    List<AssistantTurn> findRecentByUserCourseSince(@Param("userId") Long userId,
                                                    @Param("courseId") Long courseId,
                                                    @Param("since") LocalDateTime since);

    @Insert("""
        INSERT INTO ai_assistant_turn (
            session_id, request_id, status, question, answer, result_payload,
            attached_refs_json, reading_context_json, continuation_of_turn_id,
            failure_code, created_at, updated_at, completed_at
        ) VALUES (
            #{sessionId}, #{requestId}, #{status}, #{question}, #{answer},
            CAST(#{resultPayload} AS jsonb),
            CAST(#{attachedRefsJson} AS jsonb),
            CAST(#{readingContextJson} AS jsonb),
            #{continuationOfTurnId},
            #{failureCode}, #{createdAt},
            #{updatedAt}, #{completedAt}
        )
        ON CONFLICT (session_id, request_id) DO NOTHING
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertIfAbsent(AssistantTurn turn);

    @Update("""
        UPDATE ai_assistant_turn
           SET partial_content = #{partialContent},
               last_flushed_at = #{lastFlushedAt},
               updated_at = #{lastFlushedAt}
         WHERE id = #{id} AND status = 'RUNNING'
        """)
    int flushPartialIfRunning(@Param("id") Long id,
                              @Param("partialContent") String partialContent,
                              @Param("lastFlushedAt") LocalDateTime lastFlushedAt);

    @Update("""
        UPDATE ai_assistant_turn
           SET status = 'PERSISTED', answer = #{answer},
               partial_content = NULL,
               finish_reason = #{finishReason},
               result_payload = CAST(#{resultPayload} AS jsonb),
               failure_code = NULL, updated_at = #{updatedAt},
               completed_at = #{completedAt}
         WHERE id = #{id} AND status = 'RUNNING'
        """)
    int completeIfRunning(AssistantTurn turn);

    @Update("""
        UPDATE ai_assistant_turn
           SET status = 'FAILED', failure_code = #{failureCode},
               updated_at = #{updatedAt}, completed_at = #{updatedAt}
         WHERE id = #{id} AND status = 'RUNNING'
        """)
    int failIfRunning(@Param("id") Long id,
                      @Param("failureCode") String failureCode,
                      @Param("updatedAt") LocalDateTime updatedAt);

    @Update("""
        UPDATE ai_assistant_turn
           SET status = 'STOPPED', failure_code = #{failureCode},
               updated_at = #{updatedAt}, completed_at = #{updatedAt}
         WHERE id = #{id} AND status = 'RUNNING'
        """)
    int stopIfRunning(@Param("id") Long id,
                      @Param("failureCode") String failureCode,
                      @Param("updatedAt") LocalDateTime updatedAt);

    @Update("""
        UPDATE ai_assistant_turn
           SET result_payload = CAST(#{resultPayload} AS jsonb),
               updated_at = #{updatedAt}
         WHERE id = #{id} AND status = 'PERSISTED'
        """)
    int updateResultPayloadIfPersisted(@Param("id") Long id,
                                       @Param("resultPayload") String resultPayload,
                                       @Param("updatedAt") LocalDateTime updatedAt);

    @Select("SELECT id FROM ai_assistant_turn WHERE id = #{id} FOR UPDATE")
    Long lockById(@Param("id") Long id);
}
