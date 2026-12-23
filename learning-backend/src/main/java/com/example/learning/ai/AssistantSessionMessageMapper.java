package com.example.learning.ai;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;

@Mapper
public interface AssistantSessionMessageMapper extends BaseMapper<AssistantSessionMessage> {

    @Insert("""
        INSERT INTO ai_assistant_message (session_id, role, content, evidence, created_at)
        VALUES (#{sessionId}, #{role}, #{content}, CAST(#{evidence} AS jsonb), #{createdAt})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertJsonb(AssistantSessionMessage message);

    @Insert("""
        INSERT INTO ai_assistant_message (
            session_id, role, content, evidence, turn_id, turn_ordinal, created_at
        ) VALUES (
            #{sessionId}, #{role}, #{content}, CAST(#{evidence} AS jsonb),
            #{turnId}, #{turnOrdinal}, #{createdAt}
        )
        ON CONFLICT (session_id, turn_id, turn_ordinal) WHERE turn_id IS NOT NULL
        DO NOTHING
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertTurnMessage(AssistantSessionMessage message);
}
