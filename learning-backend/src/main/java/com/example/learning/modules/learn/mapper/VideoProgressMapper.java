package com.example.learning.modules.learn.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.learn.entity.VideoProgress;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 视频进度 Mapper
 */
@Mapper
public interface VideoProgressMapper extends BaseMapper<VideoProgress> {

    @Select("""
        SELECT id, user_id, resource_id, course_id, play_position AS current_time, duration, completed, updated_at
        FROM video_progress
        WHERE user_id = #{userId} AND resource_id = #{resourceId}
        LIMIT 1
    """)
    VideoProgress findByUserAndResource(@Param("userId") Long userId, 
                                         @Param("resourceId") Long resourceId);
}
