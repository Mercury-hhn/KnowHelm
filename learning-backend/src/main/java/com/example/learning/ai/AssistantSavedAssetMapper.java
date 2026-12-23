package com.example.learning.ai;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AssistantSavedAssetMapper extends BaseMapper<AssistantSavedAsset> {

    @Insert("""
        INSERT INTO ai_assistant_saved_asset (
            user_id, course_id, source_session_id, source_turn_id, source_request_id,
            source_capability, kind, status, title, selected_text, source_deleted,
            source_deleted_at, creator_user_id, idempotency_key, request_hash,
            duplicate_hash, source_payload, citations, payload, created_at, updated_at
        ) VALUES (
            #{userId}, #{courseId}, #{sourceSessionId}, #{sourceTurnId}, #{sourceRequestId},
            #{sourceCapability}, #{kind}, #{status}, #{title}, #{selectedText}, #{sourceDeleted},
            #{sourceDeletedAt}, #{creatorUserId}, #{idempotencyKey}, #{requestHash},
            #{duplicateHash}, CAST(#{sourcePayload} AS jsonb), CAST(#{citations} AS jsonb),
            CAST(#{payload} AS jsonb), #{createdAt}, #{updatedAt}
        )
        ON CONFLICT DO NOTHING
        """)
    int insertJsonb(AssistantSavedAsset asset);

    @Select("""
        SELECT *
          FROM ai_assistant_saved_asset
         WHERE user_id = #{userId}
           AND idempotency_key = #{idempotencyKey}
         LIMIT 1
        """)
    AssistantSavedAsset findByIdempotencyKey(@Param("userId") Long userId,
                                             @Param("idempotencyKey") String idempotencyKey);

    @Select("""
        SELECT *
          FROM ai_assistant_saved_asset
         WHERE user_id = #{userId}
           AND duplicate_hash = #{duplicateHash}
         ORDER BY id ASC
         LIMIT 1
        """)
    AssistantSavedAsset findByDuplicateHash(@Param("userId") Long userId,
                                            @Param("duplicateHash") String duplicateHash);
}
