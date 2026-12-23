package com.example.learning.modules.admin.model;
import lombok.Data;


/**
 * 管理端更新公告请求。
 */
@Data
public class AdminNoticeUpdateRequest {

    private String title;

    private String content;

    /**
     * 公告优先级：NORMAL/HIGH。
     */
    private String priority;
}
