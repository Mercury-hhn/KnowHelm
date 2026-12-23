package com.example.learning.modules.cms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.cms.entity.CourseRating;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 课程评分 Mapper。
 */
@Mapper
public interface CourseRatingMapper extends BaseMapper<CourseRating> {

    @Select("SELECT COALESCE(AVG(score), 0) FROM course_rating WHERE course_id = #{courseId}")
    Double getAverageScore(Long courseId);

    @Select("SELECT COUNT(*) FROM course_rating WHERE course_id = #{courseId}")
    Long getRatingCount(Long courseId);
}
