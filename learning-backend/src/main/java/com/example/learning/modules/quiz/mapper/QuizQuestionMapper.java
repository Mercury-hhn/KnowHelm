package com.example.learning.modules.quiz.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.quiz.entity.QuizQuestion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;

@Mapper
public interface QuizQuestionMapper extends BaseMapper<QuizQuestion> {

    @Insert("""
        INSERT INTO quiz_question (quiz_id, type, content, options, answer, score, sort)
        VALUES (#{quizId}, #{type}, #{content}, CAST(#{options} AS jsonb), CAST(#{answer} AS jsonb), #{score}, #{sort})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertJsonb(QuizQuestion question);
}
