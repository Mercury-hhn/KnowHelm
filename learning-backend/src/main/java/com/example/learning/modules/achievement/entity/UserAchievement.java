package com.example.learning.modules.achievement.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 用户成就记录
 */
@Data
@TableName("user_achievement")
public class UserAchievement {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 成就ID */
    private Long achievementId;

    /** 当前进度 */
    private Integer progress;

    /** 是否已解锁 */
    private Boolean unlocked;

    /** 解锁时间 */
    private LocalDateTime unlockedAt;
}
