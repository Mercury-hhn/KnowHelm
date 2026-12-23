package com.example.learning.modules.profile.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.profile.entity.UserProfile;
import org.apache.ibatis.annotations.Mapper;

/**
 * 学生画像 Mapper。
 */
@Mapper
public interface UserProfileMapper extends BaseMapper<UserProfile> {
}
