package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.KnowledgeMasteryEvent;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

/**
 * 知识点掌握度事件 Mapper。
 */
@Mapper
public interface KnowledgeMasteryEventMapper extends BaseMapper<KnowledgeMasteryEvent> {

    @Insert("""
        INSERT INTO knowledge_mastery_event (
            user_id, course_id, section_id, knowledge_point_id,
            source_type, source_id, delta_score, payload, event_time, created_at
        )
        VALUES (
            #{userId}, #{courseId}, #{sectionId}, #{knowledgePointId},
            #{sourceType}, #{sourceId}, #{deltaScore}, #{payload}::jsonb, #{eventTime}, #{createdAt}
        )
        """)
    int insertJsonb(KnowledgeMasteryEvent event);
}
