package com.example.learning.ai;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AssistantMemoryMapper extends BaseMapper<AssistantMemory> {

    @Select("""
        SELECT * FROM ai_assistant_memory
        WHERE id = #{id} AND user_id = #{userId} AND deleted_at IS NULL
        FOR UPDATE
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    AssistantMemory lockOwned(@Param("id") Long id, @Param("userId") Long userId);

    @Select("""
        SELECT * FROM ai_assistant_memory
        WHERE user_id = #{userId} AND deleted_at IS NULL AND scope_type = #{scopeType}
          AND course_id IS NOT DISTINCT FROM #{courseId}
        ORDER BY id FOR UPDATE
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<AssistantMemory> lockScoped(@Param("userId") Long userId,
                                    @Param("scopeType") String scopeType,
                                    @Param("courseId") Long courseId);

    @Update("""
        UPDATE ai_assistant_memory
        SET scope_type = #{memory.scopeType}, course_id = #{memory.courseId},
            status = #{memory.status}, content = #{memory.content}, updated_at = #{memory.updatedAt}
        WHERE id = #{memory.id} AND user_id = #{memory.userId} AND deleted_at IS NULL
        """)
    int updateEditable(@Param("memory") AssistantMemory memory);

    @Update("""
        UPDATE ai_assistant_memory SET status = #{status}, updated_at = #{updatedAt}
        WHERE id = #{id} AND user_id = #{userId} AND deleted_at IS NULL
        """)
    int updateStatus(@Param("id") Long id, @Param("userId") Long userId,
                     @Param("status") String status, @Param("updatedAt") LocalDateTime updatedAt);

    @Update("""
        UPDATE ai_assistant_memory
        SET status = 'deleted', deleted_at = #{deletedAt}, updated_at = #{deletedAt}
        WHERE id = #{id} AND user_id = #{userId} AND deleted_at IS NULL
        """)
    int markDeleted(@Param("id") Long id, @Param("userId") Long userId,
                    @Param("deletedAt") LocalDateTime deletedAt);

    @Update("""
        UPDATE ai_assistant_memory
        SET evidence_ids_json = CAST(#{evidenceIdsJson} AS jsonb), updated_at = #{updatedAt}
        WHERE id = #{id} AND user_id = #{userId} AND deleted_at IS NULL
        """)
    int updateEvidenceIdsJson(@Param("id") Long id, @Param("userId") Long userId,
                              @Param("evidenceIdsJson") String evidenceIdsJson,
                              @Param("updatedAt") LocalDateTime updatedAt);

    @Update("""
        UPDATE ai_assistant_memory
        SET use_count = use_count + 1,
            last_used_at = CURRENT_TIMESTAMP,
            updated_at = CURRENT_TIMESTAMP
        WHERE id = #{memory.id}
          AND user_id = #{memory.userId}
          AND deleted_at IS NULL
          AND status = 'active'
          AND scope_type = #{memory.scopeType}
          AND course_id IS NOT DISTINCT FROM #{memory.courseId}
          AND content = #{memory.content}
        """)
    int incrementUsage(@Param("memory") AssistantMemory memory);
}
