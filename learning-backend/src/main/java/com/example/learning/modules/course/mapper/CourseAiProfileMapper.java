package com.example.learning.modules.course.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.course.entity.CourseAiProfile;
import org.apache.ibatis.annotations.Mapper;

/**
 * 课程 AI 配置 Mapper。
 */
@Mapper
public interface CourseAiProfileMapper extends BaseMapper<CourseAiProfile> {
}

