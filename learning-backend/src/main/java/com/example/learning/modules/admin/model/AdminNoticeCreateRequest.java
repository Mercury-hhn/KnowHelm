package com.example.learning.modules.admin.model;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;

/**
 * 管理端发布公告请求。
 */
@Data
public class AdminNoticeCreateRequest {

    @NotBlank
    private String title;

    @NotBlank
    private String content;

    /**
     * 公告优先级：NORMAL/HIGH。
     */
    private String priority;
}
