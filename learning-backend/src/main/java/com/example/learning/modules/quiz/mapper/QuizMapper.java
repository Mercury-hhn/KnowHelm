package com.example.learning.modules.quiz.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.quiz.entity.Quiz;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface QuizMapper extends BaseMapper<Quiz> {
    @Select("SELECT * FROM quiz WHERE id = #{id} FOR UPDATE")
    Quiz selectForUpdate(@Param("id") Long id);

    /**
     * P0-4 FIX: Delete all quizzes by course ID for cascade deletion
     */
    @Delete("DELETE FROM quiz WHERE course_id = #{courseId}")
    void deleteByCourseId(@Param("courseId") Long courseId);
}
