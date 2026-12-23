package com.example.learning.modules.classroom.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.classroom.entity.Classroom;
import org.apache.ibatis.annotations.Mapper;

/**
 * MyBatis-Plus mapper for classroom table.
 */
@Mapper
public interface ClassroomMapper extends BaseMapper<Classroom> {
}
