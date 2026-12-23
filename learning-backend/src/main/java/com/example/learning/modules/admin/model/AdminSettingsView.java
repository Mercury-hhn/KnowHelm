package com.example.learning.modules.admin.model;

/**
 * 管理端系统设置视图。
 */
public record AdminSettingsView(
    String platformName,
    String description,
    String contactEmail,
    boolean allowRegistration,
    boolean enableAI,
    boolean maintenanceMode,
    String teacherInviteCode
) {
    public AdminSettingsView(String platformName,
                             String description,
                             String contactEmail,
                             boolean allowRegistration,
                             boolean enableAI,
                             boolean maintenanceMode) {
        this(platformName, description, contactEmail, allowRegistration, enableAI, maintenanceMode, "");
    }
}
