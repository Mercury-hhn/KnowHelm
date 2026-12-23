package com.example.learning.modules.learn.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 视频播放进度实体
 */
@Data
@TableName("video_progress")
public class VideoProgress {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 视频资源ID */
    private Long resourceId;

    /** 课程ID (可选) */
    private Long courseId;

    /** 当前播放位置（秒） */
    @TableField("play_position")
    private BigDecimal currentTime;

    /** 视频总时长（秒） */
    private BigDecimal duration;

    /** 是否已看完 */
    private Boolean completed;

    /** 更新时间 */
    private LocalDateTime updatedAt;
}
