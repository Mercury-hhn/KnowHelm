package com.example.learning.modules.calendar.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("calendar_event")
public class CalendarEvent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String title;
    private String date;
    private String time;
    private String type;
    private String note;
    private String color;
    private LocalDateTime createdAt;
}
