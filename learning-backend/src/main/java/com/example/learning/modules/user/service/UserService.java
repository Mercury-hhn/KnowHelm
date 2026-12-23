package com.example.learning.modules.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.audit.AuditEventType;
import com.example.learning.audit.AuditService;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 用户服务：支持邮箱/手机号查询或注册，并维护角色。
 */
@Service
public class UserService {

    private static final Set<String> ALLOWED_ROLES = Set.of("STUDENT", "TEACHER", "ADMIN", "PENDING");
    private static final Set<String> SELF_SELECT_ROLES = Set.of("STUDENT", "TEACHER");
    // SECURITY-08: 限制管理员可创建的角色，防止权限提升攻击
    private static final Set<String> ADMIN_CREATABLE_ROLES = Set.of("STUDENT", "TEACHER", "PENDING");

    private final UserMapper userMapper;
    private final AdminSettingsService adminSettingsService;
    private final AuditService auditService;

    public UserService(UserMapper userMapper, AdminSettingsService adminSettingsService, AuditService auditService) {
        this.userMapper = userMapper;
        this.adminSettingsService = adminSettingsService;
        this.auditService = auditService;
    }

    public List<User> findByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return userMapper.selectBatchIds(ids);
    }

    public Optional<User> findByEmail(String email) {
        if (email == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getEmail, email)));
    }

    public Optional<User> findByPhone(String phone) {
        if (phone == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getPhone, phone)));
    }

    public Optional<User> findByUsername(String username) {
        if (username == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getUsername, username)));
    }

    public Optional<User> findByAccount(String account) {
        if (account == null) {
            return Optional.empty();
        }
        String normalized = account.trim();
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        if (normalized.contains("@")) {
            return findByEmail(normalized);
        }
        if (normalized.matches("^1\\d{10}$")) {
            return findByPhone(normalized);
        }
        return findByUsername(normalized);
    }

    public Optional<User> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(userMapper.selectById(id));
    }

    /**
     * 根据渠道获取或创建用户，新用户默认角色为 PENDING。
     */
    @Transactional
    public User getOrCreate(String channel, String receiver) {
        Optional<User> existing;
        if ("email".equalsIgnoreCase(channel)) {
            existing = findByEmail(receiver);
        } else {
            existing = findByPhone(receiver);
        }
        if (existing.isPresent()) {
            return existing.get();
        }
        // OTP login is also the existing public registration entry.
        adminSettingsService.requireRegistrationAllowed();
        User user = new User();
        if ("email".equalsIgnoreCase(channel)) {
            user.setEmail(receiver);
            user.setNickname(receiver);
            user.setUsername(generateUsernameFromEmail(receiver));
        } else {
            user.setPhone(receiver);
            user.setNickname(receiver);
            user.setUsername(generateUsernameFromPhone(receiver));
        }
        user.setRole("PENDING");
        user.setCreatedAt(LocalDateTime.now());
        int inserted = "email".equalsIgnoreCase(channel)
            ? userMapper.insertOtpEmailIfAbsent(user)
            : userMapper.insertOtpPhoneIfAbsent(user);
        if (inserted == 0) {
            Optional<User> raced = "email".equalsIgnoreCase(channel)
                ? findByEmail(receiver)
                : findByPhone(receiver);
            if (raced.isPresent()) {
                return raced.get();
            }
            throw new BizException(503, "账号创建结果暂不可用，请稍后重试");
        }
        return user;
    }

    /**
     * 用户首次选择角色，学生可直接选择，教师需提供有效邀请码。
     */
    @Transactional
    public User selectRole(Long userId, String role) {
        return selectRole(userId, role, null);
    }

    @Transactional
    public User selectRole(Long userId, String role, String inviteCode) {
        String normalized = role == null ? null : role.toUpperCase();
        if (!SELF_SELECT_ROLES.contains(normalized)) {
            throw new BizException(400, "只能选择学生或教师角色");
        }
        User user = loadUser(userId);
        if (user.getRole() != null && !"PENDING".equalsIgnoreCase(user.getRole()) && !normalized.equals(user.getRole())) {
            throw new BizException(400, "角色已生效，如需调整请联系管理员");
        }
        if ("TEACHER".equals(normalized) && !"TEACHER".equalsIgnoreCase(user.getRole())) {
            adminSettingsService.requireValidTeacherInviteCode(inviteCode);
        }
        user.setRole(normalized);
        userMapper.updateById(user);
        return user;
    }

    /**
     * 管理员更新角色。
     */
    @Transactional
    public User updateRole(Long userId, String role) {
        // SECURITY-08: 使用受限的角色白名单，防止提升用户为ADMIN
        String normalized = normalizeAdminCreatableRole(role);
        User user = loadUser(userId);
        String oldRole = user.getRole();
        user.setRole(normalized);
        userMapper.updateById(user);

        // SECURITY-09: 记录角色变更审计日志
        auditService.logAsync(
            AuditEventType.ROLE_CHANGED,
            userId,
            user.getUsername(),
            "user:" + userId,
            "UPDATE_ROLE",
            true,
            String.format("Role changed from %s to %s", oldRole, normalized)
        );

        return user;
    }

    @Transactional
    public User createByAdmin(String username,
                              String nickname,
                              String email,
                              String phone,
                              String role,
                              String encodedPassword) {
        String normalizedUsername = normalizeRequiredUsername(username);
        String normalizedEmail = normalizeNullable(email);
        String normalizedPhone = normalizeNullable(phone);
        // SECURITY-08: 使用受限的角色白名单，防止创建ADMIN角色用户
        String normalizedRole = normalizeAdminCreatableRole(role);
        ensureUsernameUnique(normalizedUsername, null);
        ensureEmailUnique(normalizedEmail, null);
        ensurePhoneUnique(normalizedPhone, null);

        User user = new User();
        user.setUsername(normalizedUsername);
        user.setNickname(StringUtils.hasText(nickname) ? nickname.trim() : normalizedUsername);
        user.setEmail(normalizedEmail);
        user.setPhone(normalizedPhone);
        user.setRole(normalizedRole);
        user.setCreatedAt(LocalDateTime.now());
        if (StringUtils.hasText(encodedPassword)) {
            user.setPasswordHash(encodedPassword);
        }
        userMapper.insert(user);

        // SECURITY-09: 记录用户创建审计日志
        auditService.logAsync(
            AuditEventType.USER_CREATED,
            user.getId(),
            user.getUsername(),
            "user:" + user.getId(),
            "CREATE",
            true,
            String.format("User created with role %s by admin", normalizedRole)
        );

        return user;
    }

    @Transactional
    public User updateByAdmin(Long userId, String nickname, String email, String role) {
        User user = loadUser(userId);
        String oldRole = user.getRole();
        boolean roleChanged = false;

        if (nickname != null) {
            user.setNickname(normalizeNullable(nickname));
        }
        if (email != null) {
            String normalizedEmail = normalizeNullable(email);
            ensureEmailUnique(normalizedEmail, userId);
            user.setEmail(normalizedEmail);
        }
        if (role != null) {
            // SECURITY-08: 使用受限的角色白名单，防止将用户提升为ADMIN
            String normalizedRole = normalizeAdminCreatableRole(role);
            if (!normalizedRole.equals(oldRole)) {
                roleChanged = true;
                user.setRole(normalizedRole);
            }
        }
        userMapper.updateById(user);

        // SECURITY-09: 记录用户更新审计日志
        StringBuilder details = new StringBuilder("User updated by admin");
        if (roleChanged) {
            details.append(String.format(", role changed from %s to %s", oldRole, user.getRole()));
        }
        auditService.logAsync(
            AuditEventType.USER_UPDATED,
            userId,
            user.getUsername(),
            "user:" + userId,
            "UPDATE",
            true,
            details.toString()
        );

        return user;
    }

    @Transactional
    public void deleteByAdmin(Long operatorId, Long userId) {
        if (Objects.equals(operatorId, userId)) {
            throw new BizException(400, "不能删除当前登录管理员");
        }
        User user = loadUser(userId);
        if ("ADMIN".equalsIgnoreCase(user.getRole())) {
            Long adminCount = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getRole, "ADMIN"));
            if (adminCount != null && adminCount <= 1) {
                throw new BizException(400, "至少保留一个管理员账号");
            }
        }
        try {
            userMapper.deleteById(userId);

            // SECURITY-09: 记录用户删除审计日志
            auditService.logAsync(
                AuditEventType.USER_DELETED,
                userId,
                user.getUsername(),
                "user:" + userId,
                "DELETE",
                true,
                String.format("User deleted by admin (operatorId=%d)", operatorId)
            );
        } catch (DataIntegrityViolationException ex) {
            // SECURITY-09: 记录删除失败
            auditService.logFailure(
                AuditEventType.USER_DELETED,
                userId,
                user.getUsername(),
                "user:" + userId,
                "DELETE",
                "User has associated business data"
            );
            throw new BizException(400, "当前用户仍有关联业务数据，请先转移归属或禁用账号");
        }
    }

    /**
     * 更新用户昵称。
     */
    @Transactional
    public User updateNickname(Long userId, String nickname) {
        User user = loadUser(userId);
        user.setNickname(nickname == null ? null : nickname.trim());
        userMapper.updateById(user);
        return user;
    }

    /**
     * 重置用户密码（密码找回场景）。encodedPassword 必须已为 BCrypt 摘要。
     */
    @Transactional
    public User updatePassword(Long userId, String encodedPassword) {
        if (!StringUtils.hasText(encodedPassword)) {
            throw new BizException(400, "密码不能为空");
        }
        User user = loadUser(userId);
        user.setPasswordHash(encodedPassword);
        userMapper.updateById(user);

        // SECURITY-09: 记录密码修改审计日志
        auditService.logAsync(
            AuditEventType.PASSWORD_CHANGED,
            userId,
            user.getUsername(),
            "user:" + userId,
            "UPDATE_PASSWORD",
            true,
            "Password changed successfully"
        );

        return user;
    }

    private String generateUsernameFromEmail(String email) {
        String localPart = email == null ? "" : email.split("@")[0];
        String normalized = normalizeCandidate(localPart);
        return ensureUniqueUsername(normalized);
    }

    private String generateUsernameFromPhone(String phone) {
        String normalized = normalizeCandidate(phone);
        return ensureUniqueUsername(normalized);
    }

    private String normalizeRole(String role) {
        String normalized = role == null ? null : role.toUpperCase(Locale.ROOT);
        if (!ALLOWED_ROLES.contains(normalized)) {
            throw new BizException(400, "角色设置无效");
        }
        return normalized;
    }

    /**
     * 验证并规范化管理员可创建的角色（SECURITY-08修复）
     */
    private String normalizeAdminCreatableRole(String role) {
        String normalized = role == null ? null : role.toUpperCase(Locale.ROOT);
        if (!ADMIN_CREATABLE_ROLES.contains(normalized)) {
            throw new BizException(403, "无权创建该角色的用户");
        }
        return normalized;
    }

    private String normalizeCandidate(String raw) {
        if (raw == null) {
            raw = "";
        }
        String processed = raw.replaceAll("[^a-zA-Z0-9]", "").toLowerCase(Locale.ROOT);
        if (processed.isBlank()) {
            processed = "user";
        }
        return processed.length() > 16 ? processed.substring(0, 16) : processed;
    }

    private String ensureUniqueUsername(String base) {
        String candidate = base;
        int suffix = 1;
        while (usernameExists(candidate)) {
            candidate = base + suffix;
            if (candidate.length() > 20) {
                candidate = candidate.substring(0, 20);
            }
            suffix++;
        }
        return candidate;
    }

    private boolean usernameExists(String username) {
        Long count = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getUsername, username));
        return count != null && count > 0;
    }

    private String normalizeRequiredUsername(String username) {
        String normalized = normalizeNullable(username);
        if (!StringUtils.hasText(normalized)) {
            throw new BizException(400, "用户名不能为空");
        }
        return normalized;
    }

    private String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private void ensureUsernameUnique(String username, Long currentUserId) {
        findByUsername(username).ifPresent(existing -> {
            if (!Objects.equals(existing.getId(), currentUserId)) {
                throw new BizException(400, "用户名已存在");
            }
        });
    }

    private void ensureEmailUnique(String email, Long currentUserId) {
        if (!StringUtils.hasText(email)) {
            return;
        }
        findByEmail(email).ifPresent(existing -> {
            if (!Objects.equals(existing.getId(), currentUserId)) {
                throw new BizException(400, "邮箱已存在");
            }
        });
    }

    private void ensurePhoneUnique(String phone, Long currentUserId) {
        if (!StringUtils.hasText(phone)) {
            return;
        }
        findByPhone(phone).ifPresent(existing -> {
            if (!Objects.equals(existing.getId(), currentUserId)) {
                throw new BizException(400, "手机号已存在");
            }
        });
    }

    private User loadUser(Long userId) {
        // All callers are transactional mutations. Share the avatar writer's row
        // lock so a stale full-row update cannot overwrite another saved field.
        User user = userMapper.selectForUpdate(userId);
        if (user == null) {
            throw new BizException(404, "用户不存在");
        }
        return user;
    }
}

