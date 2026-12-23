package com.example.learning.modules.classroom.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.classroom.entity.ClassMember;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * Mapper for class_member table.
 */
@Mapper
public interface ClassMemberMapper extends BaseMapper<ClassMember> {

    @Select("""
        SELECT user_id
          FROM class_member
         WHERE class_id = #{classId}
        """)
    List<Long> listUserIdsByClassId(@Param("classId") Long classId);

    @Select("""
        SELECT user_id
          FROM class_member
         WHERE class_id = #{classId}
           AND UPPER(COALESCE(role, 'STUDENT')) = 'STUDENT'
        """)
    List<Long> listStudentUserIdsByClassId(@Param("classId") Long classId);
}
