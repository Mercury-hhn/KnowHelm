package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.WrongQuestion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 错题本 Mapper
 */
@Mapper
public interface WrongQuestionMapper extends BaseMapper<WrongQuestion> {

    @Select("""
        SELECT * FROM wrong_question 
        WHERE user_id = #{userId}
        ORDER BY created_at DESC
    """)
    List<WrongQuestion> findByUserId(@Param("userId") Long userId);

    @Select("""
        SELECT * FROM wrong_question 
        WHERE user_id = #{userId} AND course_id = #{courseId}
        ORDER BY created_at DESC
    """)
    List<WrongQuestion> findByUserAndCourse(@Param("userId") Long userId, 
                                             @Param("courseId") Long courseId);

    @Select("""
        SELECT * FROM wrong_question 
        WHERE user_id = #{userId} AND mastered = false
        ORDER BY RANDOM()
        LIMIT #{limit}
    """)
    List<WrongQuestion> findUnmasteredRandom(@Param("userId") Long userId, 
                                              @Param("limit") int limit);

    @Select("""
        SELECT COUNT(*) FROM wrong_question 
        WHERE user_id = #{userId} AND mastered = false
    """)
    Long countUnmastered(@Param("userId") Long userId);
}
