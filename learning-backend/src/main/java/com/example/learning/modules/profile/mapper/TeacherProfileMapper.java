package com.example.learning.modules.profile.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.profile.entity.TeacherProfile;
import org.apache.ibatis.annotations.Mapper;

/**
 * 教师画像 Mapper。
 */
@Mapper
public interface TeacherProfileMapper extends BaseMapper<TeacherProfile> {
}
