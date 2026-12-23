package com.example.learning.modules.admin.service;

import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.model.AdminSettingsUpdateRequest;
import com.example.learning.modules.admin.model.AdminSettingsView;
import com.example.learning.common.exception.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;

/**
 * 管理端系统设置服务。
 */
@Service
public class AdminSettingsService {

    private static final Long SETTINGS_ID = 1L;
    private static final String DEFAULT_PLATFORM_NAME = "个性化学习平台";
    private static final String DEFAULT_DESCRIPTION = "AI驱动的在线学习平台";

    private final AdminSettingsMapper adminSettingsMapper;

    @Value("${app.auth.teacher-invite-code:TEACH-2026}")
    private String defaultTeacherInviteCode = "TEACH-2026";

    public AdminSettingsService(AdminSettingsMapper adminSettingsMapper) {
        this.adminSettingsMapper = adminSettingsMapper;
    }

    public AdminSettingsView getSettings() {
        return toView(getOrCreateSettings());
    }

    public boolean isAiEnabled() {
        // Re-read inside long transactions; the ordinary mapper read may reuse its session cache.
        AdminSettings settings = adminSettingsMapper.selectCurrentById(SETTINGS_ID);
        // Match the existing default without creating settings from a background read.
        return settings == null || settings.getEnableAi() == null || Boolean.TRUE.equals(settings.getEnableAi());
    }

    public void requireAiEnabled() {
        if (!isAiEnabled()) {
            throw new BizException(503, "AI 功能已被管理员关闭");
        }
    }

    public void requireRegistrationAllowed() {
        AdminSettings settings = adminSettingsMapper.selectCurrentById(SETTINGS_ID);
        if (settings != null && Boolean.FALSE.equals(settings.getAllowRegistration())) {
            throw new BizException(403, "新用户注册已被管理员关闭，请联系管理员");
        }
    }

    /**
     * P0-04: 校验教师自助注册邀请码。
     * 数据库中显式配置时以数据库为准（置空串表示暂停教师自助选角）；未配置（null）时回退至应用配置默认值。
     */
    public void requireValidTeacherInviteCode(String submittedCode) {
        AdminSettings settings = adminSettingsMapper.selectCurrentById(SETTINGS_ID);
        String expected = (settings != null && settings.getTeacherInviteCode() != null)
            ? settings.getTeacherInviteCode().trim()
            : (defaultTeacherInviteCode == null ? "" : defaultTeacherInviteCode.trim());
        if (!StringUtils.hasText(expected)) {
            throw new BizException(403, "当前已关闭教师自助注册，请联系管理员开通教师账号");
        }
        String candidate = submittedCode == null ? "" : submittedCode.trim();
        if (candidate.isEmpty() || !MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.UTF_8),
            candidate.getBytes(StandardCharsets.UTF_8))) {
            throw new BizException(403, "教师邀请码无效，请联系管理员获取有效邀请码");
        }
    }

    public boolean isMaintenanceMode() {
        return Boolean.TRUE.equals(getOrCreateSettings().getMaintenanceMode());
    }

    @Transactional
    public AdminSettingsView updateSettings(AdminSettingsUpdateRequest request, Long operatorId) {
        AdminSettings settings = getOrCreateSettings();
        String platformName = null;
        String description = null;
        String contactEmail = null;
        Boolean allowRegistration = null;
        Boolean enableAi = null;
        Boolean maintenanceMode = null;
        if (request.getPlatformName() != null) {
            platformName = normalizeRequiredText(request.getPlatformName(), DEFAULT_PLATFORM_NAME);
        }
        if (request.getDescription() != null) {
            description = normalizeRequiredText(request.getDescription(), DEFAULT_DESCRIPTION);
        }
        if (request.getContactEmail() != null) {
            contactEmail = normalizeOptionalText(request.getContactEmail());
        }
        if (request.getAllowRegistration() != null) {
            allowRegistration = request.getAllowRegistration();
        }
        if (request.getEnableAI() != null) {
            enableAi = request.getEnableAI();
        }
        if (request.getMaintenanceMode() != null) {
            maintenanceMode = request.getMaintenanceMode();
        }
        LocalDateTime now = LocalDateTime.now();
        int updated = adminSettingsMapper.updateFields(SETTINGS_ID, platformName, description, contactEmail,
            allowRegistration, enableAi, maintenanceMode, now, operatorId);
        if (updated != 1) {
            throw new BizException(503, "系统设置暂时不可用，请稍后重试");
        }
        if (request.getTeacherInviteCode() != null) {
            String normalizedInviteCode = normalizeOptionalText(request.getTeacherInviteCode());
            if (normalizedInviteCode.length() > 64) {
                throw new BizException(400, "教师邀请码长度不能超过 64 个字符");
            }
            adminSettingsMapper.updateTeacherInviteCode(SETTINGS_ID, normalizedInviteCode, now, operatorId);
        }
        AdminSettings persisted = adminSettingsMapper.selectCurrentById(SETTINGS_ID);
        if (persisted == null) {
            throw new BizException(503, "系统设置暂时不可用，请稍后重试");
        }
        return toView(persisted);
    }

    private AdminSettings getOrCreateSettings() {
        AdminSettings settings = adminSettingsMapper.selectById(SETTINGS_ID);
        if (settings != null) {
            fillDefaults(settings);
            return settings;
        }
        AdminSettings created = new AdminSettings();
        created.setId(SETTINGS_ID);
        created.setPlatformName(DEFAULT_PLATFORM_NAME);
        created.setDescription(DEFAULT_DESCRIPTION);
        created.setContactEmail("");
        created.setAllowRegistration(true);
        created.setEnableAi(true);
        created.setMaintenanceMode(false);
        created.setUpdatedAt(LocalDateTime.now());
        adminSettingsMapper.insertIfAbsent(created);
        AdminSettings persisted = adminSettingsMapper.selectCurrentById(SETTINGS_ID);
        if (persisted != null) {
            fillDefaults(persisted);
            return persisted;
        }
        throw new BizException(503, "系统设置暂时不可用，请稍后重试");
    }

    private void fillDefaults(AdminSettings settings) {
        if (!StringUtils.hasText(settings.getPlatformName())) {
            settings.setPlatformName(DEFAULT_PLATFORM_NAME);
        }
        if (!StringUtils.hasText(settings.getDescription())) {
            settings.setDescription(DEFAULT_DESCRIPTION);
        }
        if (settings.getContactEmail() == null) {
            settings.setContactEmail("");
        }
        if (settings.getAllowRegistration() == null) {
            settings.setAllowRegistration(true);
        }
        if (settings.getEnableAi() == null) {
            settings.setEnableAi(true);
        }
        if (settings.getMaintenanceMode() == null) {
            settings.setMaintenanceMode(false);
        }
    }

    private AdminSettingsView toView(AdminSettings settings) {
        fillDefaults(settings);
        String inviteCode = settings.getTeacherInviteCode() != null
            ? settings.getTeacherInviteCode()
            : (defaultTeacherInviteCode == null ? "" : defaultTeacherInviteCode);
        return new AdminSettingsView(
            settings.getPlatformName(),
            settings.getDescription(),
            settings.getContactEmail(),
            Boolean.TRUE.equals(settings.getAllowRegistration()),
            Boolean.TRUE.equals(settings.getEnableAi()),
            Boolean.TRUE.equals(settings.getMaintenanceMode()),
            inviteCode
        );
    }

    private String normalizeRequiredText(String value, String fallback) {
        if (!StringUtils.hasText(value)) {
            return fallback;
        }
        return value.trim();
    }

    private String normalizeOptionalText(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        return value.trim();
    }
}
