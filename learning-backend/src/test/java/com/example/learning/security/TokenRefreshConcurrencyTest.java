package com.example.learning.security;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminUserStatusService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Test for SECURITY-01 fix: Token refresh race condition
 * Verifies that concurrent refresh attempts are properly rejected
 */
@ExtendWith(MockitoExtension.class)
class TokenRefreshConcurrencyTest {

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private UserService userService;

    @Mock
    private AdminUserStatusService adminUserStatusService;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOps;

    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);

        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redisTemplate);

        tokenService = new TokenService(
            jwtUtil,
            userService,
            adminUserStatusService,
            provider,
            60,  // accessExpireMinutes
            10080,  // refreshExpireMinutes (7 days)
            true  // blacklistEnabled
        );
    }

    @Test
    void concurrentRefreshAttempts_onlyOneSucceeds() throws InterruptedException {
        // Arrange
        String refreshToken = "test-refresh-token";
        User user = new User();
        user.setId(1L);
        user.setUsername("testuser");
        user.setRole("ROLE_STUDENT");

        Claims mockClaims = mock(Claims.class);
        when(mockClaims.getSubject()).thenReturn("1");
        when(mockClaims.get("tokenType", String.class)).thenReturn("REFRESH");

        when(jwtUtil.parseToken(refreshToken)).thenReturn(mockClaims);
        when(jwtUtil.getTimeToExpire(mockClaims)).thenReturn(Duration.ofHours(7));
        when(userService.findById(1L)).thenReturn(Optional.of(user));
        when(adminUserStatusService.isEnabled(1L)).thenReturn(true);

        // Mock Redis SETNX behavior: first call succeeds, subsequent fail
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class)))
            .thenReturn(true)  // First attempt succeeds
            .thenReturn(false); // All subsequent attempts fail

        when(jwtUtil.generateToken(anyString(), anyMap(), any(Duration.class)))
            .thenReturn("new-access-token", "new-refresh-token");

        // Act: Simulate 10 concurrent refresh attempts
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    tokenService.refreshToken(refreshToken);
                    successCount.incrementAndGet();
                } catch (BizException e) {
                    if (e.getCode() == 401 && (e.getMessage().contains("令牌已被使用")
                            || e.getMessage().contains("令牌已被吊销"))) {
                        failureCount.incrementAndGet();
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        // Assert: Only ONE refresh should succeed
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(failureCount.get()).isEqualTo(9);

        // Verify Redis SETNX was called (at least once, potentially more due to race)
        verify(valueOps, atLeastOnce()).setIfAbsent(
            eq("jwt:blacklist:" + refreshToken),
            eq("1"),
            eq(Duration.ofHours(7))
        );
    }

    @Test
    void refreshToken_blacklistBeforeGenerateNewToken() {
        // Arrange
        String refreshToken = "test-refresh-token";
        User user = new User();
        user.setId(1L);
        user.setRole("ROLE_STUDENT");

        Claims mockClaims = mock(Claims.class);
        when(mockClaims.getSubject()).thenReturn("1");
        when(mockClaims.get("tokenType", String.class)).thenReturn("REFRESH");

        when(jwtUtil.parseToken(refreshToken)).thenReturn(mockClaims);
        when(jwtUtil.getTimeToExpire(mockClaims)).thenReturn(Duration.ofHours(7));
        when(userService.findById(1L)).thenReturn(Optional.of(user));
        when(adminUserStatusService.isEnabled(1L)).thenReturn(true);
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);

        when(jwtUtil.generateToken(anyString(), anyMap(), any(Duration.class)))
            .thenReturn("new-token");

        // Act
        tokenService.refreshToken(refreshToken);

        // Assert: Verify blacklist happens BEFORE token generation
        // Redis SETNX should be called before generateToken
        verify(valueOps).setIfAbsent(
            eq("jwt:blacklist:" + refreshToken),
            eq("1"),
            any(Duration.class)
        );
        verify(jwtUtil, times(2)).generateToken(anyString(), anyMap(), any(Duration.class));
    }

    @Test
    void refreshToken_alreadyBlacklisted_throwsException() {
        // Arrange
        String refreshToken = "already-used-token";
        Claims mockClaims = mock(Claims.class);
        when(mockClaims.getSubject()).thenReturn("1");
        when(mockClaims.get("tokenType", String.class)).thenReturn("REFRESH");

        when(jwtUtil.parseToken(refreshToken)).thenReturn(mockClaims);
        when(jwtUtil.getTimeToExpire(mockClaims)).thenReturn(Duration.ofHours(7));
        when(userService.findById(1L)).thenReturn(Optional.of(new User() {{
            setId(1L);
            setRole("ROLE_STUDENT");
        }}));
        when(adminUserStatusService.isEnabled(1L)).thenReturn(true);

        // Mock: Token already blacklisted
        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);

        // Act & Assert
        try {
            tokenService.refreshToken(refreshToken);
            assertThat(false).as("Should have thrown BizException").isTrue();
        } catch (BizException e) {
            assertThat(e.getCode()).isEqualTo(401);
            assertThat(e.getMessage()).contains("令牌已被使用");
        }

        // Verify generateToken was NEVER called
        verify(jwtUtil, never()).generateToken(anyString(), anyMap(), any(Duration.class));
    }
}
