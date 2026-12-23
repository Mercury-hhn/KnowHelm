package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.KnowledgePoint;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 知识点 Mapper。
 */
@Mapper
public interface KnowledgePointMapper extends BaseMapper<KnowledgePoint> {

    @Select("""
        SELECT * FROM knowledge_point
         WHERE course_id = #{courseId}
         ORDER BY sort, id
        """)
    List<KnowledgePoint> findByCourse(@Param("courseId") Long courseId);

    @Select("""
        SELECT * FROM knowledge_point
         WHERE section_id = #{sectionId}
         ORDER BY sort, id
        """)
    List<KnowledgePoint> findBySection(@Param("sectionId") Long sectionId);
}
