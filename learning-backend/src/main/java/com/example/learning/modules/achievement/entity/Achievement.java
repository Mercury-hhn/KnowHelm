package com.example.learning.modules.achievement.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 成就定义实体
 */
@Data
@TableName("achievement")
public class Achievement {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 成就代码 */
    private String code;

    /** 成就名称 */
    private String name;

    /** 成就描述 */
    private String description;

    /** 图标 */
    private String icon;

    /** 类别: learning, streak, course, social */
    private String category;

    /** 达成条件值 */
    private Integer threshold;

    /** 稀有度: common, rare, epic, legendary */
    private String rarity;

    /** 积分奖励 */
    private Integer points;
}
