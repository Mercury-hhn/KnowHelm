package com.example.learning.modules.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.knowledge.entity.KnowledgeRelation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface KnowledgeRelationMapper extends BaseMapper<KnowledgeRelation> {

    @Select("SELECT * FROM knowledge_relation WHERE source_id = #{entityId} OR target_id = #{entityId}")
    List<KnowledgeRelation> findByEntityId(@Param("entityId") Long entityId);

    @Select("""
        SELECT kr.* FROM knowledge_relation kr
        WHERE EXISTS (
            SELECT 1 FROM knowledge_entity ke
            WHERE ke.course_id = #{courseId} AND (kr.source_id = ke.id OR kr.target_id = ke.id)
        )
        """)
    List<KnowledgeRelation> findByCourseId(@Param("courseId") Long courseId);

    @Select("""
        SELECT * FROM knowledge_relation
        WHERE source_id = #{sourceId}
          AND target_id = #{targetId}
          AND relation_type = #{relationType}
        LIMIT 1
        """)
    KnowledgeRelation findByPair(@Param("sourceId") Long sourceId,
                                 @Param("targetId") Long targetId,
                                 @Param("relationType") String relationType);

    @Update("""
        UPDATE knowledge_relation
        SET strength = #{strength}
        WHERE id = #{id}
        """)
    int updateStrength(@Param("id") Long id,
                       @Param("strength") Double strength);
}
