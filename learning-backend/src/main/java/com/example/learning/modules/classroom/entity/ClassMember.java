package com.example.learning.modules.classroom.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 班级成员实体。
 */
@Data
@TableName("class_member")
public class ClassMember {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long classId;

    private Long userId;

    private String role;

    private String remarkName;

    private LocalDateTime joinedAt;
}
