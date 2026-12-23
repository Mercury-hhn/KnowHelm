package com.example.learning.security;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminUserStatusService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import io.jsonwebtoken.Claims;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Token Service 负责生成访问/刷新令牌，并提供令牌吊销与黑名单控制。
 */
@Slf4j
@Service
public class TokenService {

    private static final String BLACKLIST_PREFIX = "jwt:blacklist:";
    private static final String USER_REVOKE_PREFIX = "jwt:user-revoked-before:";
    private final Map<Long, Long> fallbackUserRevokedBefore = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * P2-01: 吊销指定用户的全部既有会话（如重置密码后立即使旧 Access/Refresh Token 失效）。
     */
    public void revokeUserSessions(Long userId) {
        if (!blacklistEnabled || userId == null) {
            return;
        }
        long revokedAtEpochSecond = Instant.now().getEpochSecond();
        fallbackUserRevokedBefore.put(userId, revokedAtEpochSecond);
        if (redisTemplate != null) {
            try {
                Duration ttl = refreshTtl.compareTo(accessTtl) >= 0 ? refreshTtl : accessTtl;
                redisTemplate.opsForValue().set(
                    USER_REVOKE_PREFIX + userId,
                    String.valueOf(revokedAtEpochSecond),
                    ttl
                );
            } catch (DataAccessException ex) {
                throw revocationUnavailable();
            }
        }
    }

    public boolean isRevokedForUser(Long userId, java.util.Date issuedAt) {
        if (!blacklistEnabled || userId == null) {
            return false;
        }
        Long revokedBefore = fallbackUserRevokedBefore.get(userId);
        if (revokedBefore == null && redisTemplate != null) {
            try {
                String raw = redisTemplate.opsForValue().get(USER_REVOKE_PREFIX + userId);
                if (StringUtils.hasText(raw)) {
                    revokedBefore = Long.parseLong(raw.trim());
                    fallbackUserRevokedBefore.put(userId, revokedBefore);
                }
            } catch (DataAccessException ex) {
                throw revocationUnavailable();
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        if (revokedBefore == null) {
            return false;
        }
        long issuedSecond = issuedAt == null ? 0L : issuedAt.toInstant().getEpochSecond();
        return issuedSecond <= revokedBefore;
    }
    private static final int LOCAL_BLACKLIST_LIMIT = 100_000;

    private final JwtUtil jwtUtil;
    private final UserService userService;
    private final StringRedisTemplate redisTemplate;
    private final Duration accessTtl;
    private final Duration refreshTtl;
    private final Map<String, Instant> fallbackBlacklist = new ConcurrentHashMap<>();
    private final boolean blacklistEnabled;
    private final AdminUserStatusService adminUserStatusService;

    public TokenService(JwtUtil jwtUtil,
                        UserService userService,
                        AdminUserStatusService adminUserStatusService,
                        ObjectProvider<StringRedisTemplate> redisTemplateProvider,
                        @Value("${jwt.expireMinutes}") long accessExpireMinutes,
                        @Value("${jwt.refreshExpireMinutes}") long refreshExpireMinutes,
                        @Value("${jwt.blacklist-enabled:true}") boolean blacklistEnabled) {
        this.jwtUtil = jwtUtil;
        this.userService = userService;
        this.adminUserStatusService = adminUserStatusService;
        this.redisTemplate = redisTemplateProvider.getIfAvailable();
        this.accessTtl = Duration.ofMinutes(accessExpireMinutes);
        this.refreshTtl = Duration.ofMinutes(refreshExpireMinutes);
        this.blacklistEnabled = blacklistEnabled;
    }

    public TokenPair generateTokenPair(User user) {
        Instant now = Instant.now();
        Instant accessExpire = now.plus(accessTtl);
        Instant refreshExpire = now.plus(refreshTtl);

        String role = Optional.ofNullable(user.getRole()).orElse("PENDING");
        String accessToken = jwtUtil.generateToken(
            user.getId().toString(),
            Map.of(
                "role", role,
                "tokenType", TokenType.ACCESS.name()
            ),
            accessTtl
        );

        String refreshToken = jwtUtil.generateToken(
            user.getId().toString(),
            Map.of(
                "role", role,
                "tokenType", TokenType.REFRESH.name()
            ),
            refreshTtl
        );

        return new TokenPair(accessToken, refreshToken, accessExpire, refreshExpire, role);
    }

    public TokenPair refreshToken(String refreshToken) {
        Claims claims = parseAndValidate(refreshToken, TokenType.REFRESH);
        String userId = claims.getSubject();
        User user = userService.findById(Long.valueOf(userId))
            .orElseThrow(() -> new BizException(404, "用户不存在或已被禁用"));
        if (!adminUserStatusService.isEnabled(user.getId())) {
            throw new BizException(403, "账号已被禁用，请联系管理员");
        }

        // SECURITY-01 FIX: Atomically blacklist BEFORE generating new token
        // Use Redis SETNX to ensure only one refresh succeeds
        Duration ttl = jwtUtil.getTimeToExpire(claims);
        if (!atomicBlacklist(refreshToken, ttl)) {
            throw new BizException(401, "令牌已被使用，请使用最新的令牌");
        }

        return generateTokenPair(user);
    }

    /**
     * Atomically blacklist a token using Redis SETNX.
     * Returns true if blacklist succeeded (first attempt), false if already blacklisted.
     */
    private boolean atomicBlacklist(String token, Duration ttl) {
        if (!blacklistEnabled) {
            return true;
        }
        if (ttl.isNegative() || ttl.isZero()) {
            return false;
        }

        // Reserve locally before touching Redis: even an ambiguous write must not
        // permit this node to reuse the token. Redis SETNX remains authoritative
        // across nodes; this mirror survives only this JVM's lifetime.
        if (!rememberRevocation(token, ttl)) return false;
        if (redisTemplate != null) {
            try {
                // SETNX: set if not exists - atomic operation
                Boolean result = redisTemplate.opsForValue().setIfAbsent(
                    BLACKLIST_PREFIX + token,
                    "1",
                    ttl
                );
                if (result == null) throw revocationUnavailable();
                return result;
            } catch (DataAccessException ex) {
                throw revocationUnavailable();
            }
        }
        return true;
    }

    public void blacklist(String token) {
        if (!blacklistEnabled) {
            return;
        }
        Claims claims = jwtUtil.parseToken(token);
        Duration ttl = jwtUtil.getTimeToExpire(claims);
        blacklist(token, ttl);
    }

    public boolean isBlacklisted(String token) {
        if (!blacklistEnabled) {
            return false;
        }
        if (!StringUtils.hasText(token)) {
            return false;
        }
        Instant expireAt = fallbackBlacklist.get(token);
        if (expireAt != null) {
            if (expireAt.isAfter(Instant.now())) return true;
            fallbackBlacklist.remove(token, expireAt);
        }
        if (redisTemplate != null) {
            try {
                Boolean exists = redisTemplate.hasKey(BLACKLIST_PREFIX + token);
                if (exists == null) throw revocationUnavailable();
                return exists;
            } catch (DataAccessException ex) {
                throw revocationUnavailable();
            }
        }
        return false;
    }

    public Claims parseAndValidate(String token, TokenType expectedType) {
        Claims claims = jwtUtil.parseToken(token);
        if (jwtUtil.getTimeToExpire(claims).isZero()) {
            throw new BizException(401, "令牌已过期，请重新登录");
        }
        String tokenType = claims.get("tokenType", String.class);
        if (tokenType == null || !expectedType.name().equalsIgnoreCase(tokenType)) {
            throw new BizException(401, "令牌类型不匹配");
        }
        if (isBlacklisted(token)) {
            throw new BizException(401, "令牌已被吊销");
        }
        String subject = claims.getSubject();
        if (StringUtils.hasText(subject)) {
            try {
                Long uid = Long.valueOf(subject);
                if (isRevokedForUser(uid, claims.getIssuedAt())) {
                    throw new BizException(401, "密码已变更，会话已失效，请重新登录");
                }
            } catch (NumberFormatException ignored) {
                // non-numeric subject handled by caller
            }
        }
        return claims;
    }

    private void blacklist(String token, Duration ttl) {
        if (!blacklistEnabled) {
            return;
        }
        if (ttl.isNegative() || ttl.isZero()) {
            return;
        }
        rememberRevocation(token, ttl);
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(BLACKLIST_PREFIX + token, "1", ttl);
            } catch (DataAccessException ex) {
                throw revocationUnavailable();
            }
        }
    }

    private boolean rememberRevocation(String token, Duration ttl) {
        synchronized (fallbackBlacklist) {
            Instant now = Instant.now();
            fallbackBlacklist.entrySet().removeIf(entry -> !entry.getValue().isAfter(now));
            if (fallbackBlacklist.containsKey(token)) return false;
            // Never evict a live revocation to make room for another token.
            if (fallbackBlacklist.size() >= LOCAL_BLACKLIST_LIMIT) throw revocationUnavailable();
            fallbackBlacklist.put(token, Instant.now().plus(ttl));
            return true;
        }
    }

    private BizException revocationUnavailable() {
        return new BizException(503, "令牌吊销服务暂不可用，请稍后重试");
    }

    public record TokenPair(String accessToken,
                            String refreshToken,
                            Instant accessTokenExpireAt,
                            Instant refreshTokenExpireAt,
                            String role) {
    }
}
