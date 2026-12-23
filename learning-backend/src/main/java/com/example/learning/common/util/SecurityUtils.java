package com.example.learning.common.util;

import com.example.learning.common.exception.BizException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;

/**
 * 安全工具类：统一提供从 Authentication 对象中提取用户信息的辅助方法，
 * 消除各 Controller 中重复的 currentUserId / isAdmin / hasAuthority 代码。
 */
public final class SecurityUtils {

    private SecurityUtils() {}

    /**
     * 从认证信息中提取当前用户 ID，若未登录则抛出 401 异常。
     */
    public static Long currentUserId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails details)) {
            throw new BizException(401, "未登录或会话已失效");
        }
        return Long.valueOf(details.getUsername());
    }

    /**
     * 从认证信息中提取当前用户 ID，未登录时返回 null（用于允许匿名访问的接口）。
     */
    public static Long currentUserIdOrNull(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof UserDetails details)) {
            return null;
        }
        return Long.valueOf(details.getUsername());
    }

    /**
     * 判断当前用户是否拥有 ADMIN 角色。
     */
    public static boolean isAdmin(Authentication authentication) {
        return hasAuthority(authentication, "ADMIN");
    }

    /**
     * 判断当前用户是否拥有指定权限。
     */
    public static boolean hasAuthority(Authentication authentication, String authority) {
        if (authentication == null || authority == null) {
            return false;
        }
        Collection<? extends GrantedAuthority> authorities = authentication.getAuthorities();
        return authorities.stream().anyMatch(item -> authority.equalsIgnoreCase(item.getAuthority()));
    }

    /**
     * 获取当前用户的首个角色名，无角色时返回 null。
     */
    public static String currentRole(Authentication authentication) {
        if (authentication == null) {
            return null;
        }
        return authentication.getAuthorities().stream()
            .findFirst()
            .map(GrantedAuthority::getAuthority)
            .orElse(null);
    }
}
