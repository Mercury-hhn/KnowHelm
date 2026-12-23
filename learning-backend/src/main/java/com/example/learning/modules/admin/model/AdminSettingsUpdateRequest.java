package com.example.learning.modules.admin.model;


/**
 * 管理端系统设置更新请求。
 */
public class AdminSettingsUpdateRequest {

    private String platformName;

    private String description;

    private String contactEmail;

    private Boolean allowRegistration;

    private Boolean enableAI;

    private Boolean maintenanceMode;

    private String teacherInviteCode;

    // Getters and Setters
    public String getPlatformName() {
        return platformName;
    }

    public void setPlatformName(String platformName) {
        this.platformName = platformName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public Boolean getAllowRegistration() {
        return allowRegistration;
    }

    public void setAllowRegistration(Boolean allowRegistration) {
        this.allowRegistration = allowRegistration;
    }

    public Boolean getEnableAI() {
        return enableAI;
    }

    public void setEnableAI(Boolean enableAI) {
        this.enableAI = enableAI;
    }

    public Boolean getMaintenanceMode() {
        return maintenanceMode;
    }

    public void setMaintenanceMode(Boolean maintenanceMode) {
        this.maintenanceMode = maintenanceMode;
    }

    public String getTeacherInviteCode() {
        return teacherInviteCode;
    }

    public void setTeacherInviteCode(String teacherInviteCode) {
        this.teacherInviteCode = teacherInviteCode;
    }
}
