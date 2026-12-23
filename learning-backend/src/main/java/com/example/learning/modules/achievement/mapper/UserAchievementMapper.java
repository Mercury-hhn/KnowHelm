package com.example.learning.modules.achievement.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.learning.modules.achievement.entity.UserAchievement;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 用户成就 Mapper
 */
@Mapper
public interface UserAchievementMapper extends BaseMapper<UserAchievement> {

    @Select("""
        SELECT ua.*, a.name, a.description, a.icon, a.category, a.rarity, a.points
        FROM user_achievement ua
        JOIN achievement a ON ua.achievement_id = a.id
        WHERE ua.user_id = #{userId}
        ORDER BY ua.unlocked DESC, ua.unlocked_at DESC
    """)
    List<UserAchievement> findByUserWithDetails(@Param("userId") Long userId);

    @Select("""
        SELECT COUNT(*) FROM user_achievement 
        WHERE user_id = #{userId} AND unlocked = true
    """)
    Long countUnlocked(@Param("userId") Long userId);
}
