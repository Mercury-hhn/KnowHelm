package com.example.learning.modules.achievement.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.achievement.entity.Achievement;
import org.apache.ibatis.annotations.Mapper;

/**
 * 成就定义 Mapper
 */
@Mapper
public interface AchievementMapper extends BaseMapper<Achievement> {
}
