package com.example.learning.audit;

/**
 * 安全审计事件类型枚举
 * 修复 SECURITY-09: 安全事件日志不足
 */
public enum AuditEventType {
    // 认证相关
    LOGIN_SUCCESS("用户登录成功"),
    LOGIN_FAILED("用户登录失败"),
    LOGOUT("用户登出"),
    PASSWORD_RESET_REQUESTED("密码重置请求"),
    PASSWORD_RESET_COMPLETED("密码重置完成"),
    PASSWORD_CHANGED("密码修改"),
    OTP_SENT("OTP发送"),
    OTP_VERIFIED("OTP验证成功"),
    OTP_FAILED("OTP验证失败"),
    OTP_VERIFY_SUCCESS("OTP验证成功"),
    OTP_VERIFY_FAILED("OTP验证失败"),

    // 授权和角色变更
    ROLE_CHANGED("用户角色变更"),
    PERMISSION_GRANTED("权限授予"),
    PERMISSION_REVOKED("权限撤销"),
    UNAUTHORIZED_ACCESS_ATTEMPT("未授权访问尝试"),

    // 用户管理
    USER_CREATED("用户创建"),
    USER_UPDATED("用户信息更新"),
    USER_DELETED("用户删除"),
    USER_STATUS_CHANGED("用户状态变更"),

    // 敏感数据访问
    SENSITIVE_DATA_ACCESSED("敏感数据访问"),
    BULK_DATA_EXPORT("批量数据导出"),

    // 系统配置
    SYSTEM_CONFIG_CHANGED("系统配置变更"),
    FEATURE_TOGGLE_CHANGED("功能开关变更");

    private final String description;

    AuditEventType(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}
