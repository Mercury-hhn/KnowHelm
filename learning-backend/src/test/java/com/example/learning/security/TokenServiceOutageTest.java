package com.example.learning.security;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminUserStatusService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Deterministic mock outage tests; these do not restart Redis or the application. */
class TokenServiceOutageTest {
    private final JwtUtil jwt = mock(JwtUtil.class);
    private final UserService users = mock(UserService.class);
    private final AdminUserStatusService status = mock(AdminUserStatusService.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final Claims claims = mock(Claims.class);
    private final Duration ttl = Duration.ofMinutes(30);

    private TokenService service(boolean configuredRedis) {
        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(configuredRedis ? redis : null);
        when(redis.opsForValue()).thenReturn(values);
        when(jwt.parseToken(anyString())).thenReturn(claims);
        when(jwt.getTimeToExpire(claims)).thenReturn(ttl);
        return new TokenService(jwt, users, status, provider, 60, 10080, true);
    }

    private void allowRefresh() {
        when(claims.getSubject()).thenReturn("1");
        when(claims.get("tokenType", String.class)).thenReturn("REFRESH");
        User user = new User();
        user.setId(1L);
        user.setRole("STUDENT");
        when(users.findById(1L)).thenReturn(Optional.of(user));
        when(status.isEnabled(1L)).thenReturn(true);
        when(jwt.generateToken(anyString(), anyMap(), any(Duration.class))).thenReturn("replacement");
    }

    private void assertUnavailable(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BizException.class,
            error -> assertThat(error.getCode()).isEqualTo(503));
    }

    private void assertNoMint() {
        verify(jwt, never()).generateToken(anyString(), anyMap(), any(Duration.class));
    }

    @Test
    void successfulLogoutRemainsLocallyRevokedAfterRedisEmptiesOrFails() {
        TokenService service = service(true);
        service.blacklist("revoked");
        verify(values).set("jwt:blacklist:revoked", "1", ttl);
        when(redis.hasKey(anyString())).thenReturn(false);
        assertThat(service.isBlacklisted("revoked")).isTrue();
        when(redis.hasKey(anyString())).thenThrow(new QueryTimeoutException("unavailable"));
        assertThat(service.isBlacklisted("revoked")).isTrue();
        verify(redis, never()).hasKey(anyString());
    }

    @Test
    void configuredReadFailuresAndAmbiguousReplyCannotRefresh() {
        TokenService service = service(true);
        allowRefresh();
        for (DataAccessException failure : List.of(
                new DataAccessResourceFailureException("unavailable"), new QueryTimeoutException("timeout"))) {
            doThrow(failure).when(redis).hasKey(anyString());
            assertUnavailable(() -> service.refreshToken("unrevoked"));
        }
        doReturn(null).when(redis).hasKey(anyString());
        assertUnavailable(() -> service.refreshToken("unrevoked"));
        verifyNoInteractions(values);
        assertNoMint();
    }

    @Test
    void configuredLogoutWriteFailureRetainsLocalDenialAndReportsFailure() {
        TokenService service = service(true);
        for (DataAccessException failure : List.of(
                new DataAccessResourceFailureException("unavailable"), new QueryTimeoutException("timeout"))) {
            String token = failure.getClass().getSimpleName();
            doThrow(failure).when(values).set("jwt:blacklist:" + token, "1", ttl);
            assertUnavailable(() -> service.blacklist(token));
            assertThat(service.isBlacklisted(token)).isTrue();
        }
        verify(redis, never()).hasKey(anyString());
        assertNoMint();
    }

    @Test
    void configuredSetNxFailuresAndNullReplyNeverMintOrPermitRetry() {
        TokenService service = service(true);
        allowRefresh();
        for (DataAccessException failure : List.of(
                new DataAccessResourceFailureException("unavailable"), new QueryTimeoutException("timeout"))) {
            String token = failure.getClass().getSimpleName();
            when(values.setIfAbsent("jwt:blacklist:" + token, "1", ttl)).thenThrow(failure);
            assertUnavailable(() -> service.refreshToken(token));
            assertThat(service.isBlacklisted(token)).isTrue();
            assertThatThrownBy(() -> service.refreshToken(token)).isInstanceOfSatisfying(BizException.class,
                error -> assertThat(error.getCode()).isEqualTo(401));
        }
        when(values.setIfAbsent("jwt:blacklist:ambiguous", "1", ttl)).thenReturn(null);
        assertUnavailable(() -> service.refreshToken("ambiguous"));
        assertThat(service.isBlacklisted("ambiguous")).isTrue();
        assertNoMint();
    }

    @Test
    void successfulRefreshReservationSurvivesRedisLossAndBlocksDuplicate() {
        TokenService service = service(true);
        allowRefresh();
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        service.refreshToken("refresh");
        when(redis.hasKey(anyString())).thenReturn(false);
        assertThatThrownBy(() -> service.refreshToken("refresh")).isInstanceOfSatisfying(BizException.class,
            error -> assertThat(error.getCode()).isEqualTo(401));
        verify(values, times(1)).setIfAbsent("jwt:blacklist:refresh", "1", ttl);
        verify(jwt, times(2)).generateToken(anyString(), anyMap(), any(Duration.class));
    }

    @Test
    void explicitNoRedisModeRevokesLocallyAndAllowsOnlyOneConcurrentRefresh() throws Exception {
        TokenService service = service(false);
        allowRefresh();
        service.blacklist("logout");
        assertThat(service.isBlacklisted("logout")).isTrue();
        assertThat(service.isBlacklisted("unknown")).isFalse();
        int count = 10;
        var executor = Executors.newFixedThreadPool(count);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(count);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger rejections = new AtomicInteger();
        try {
            for (int i = 0; i < count; i++) executor.submit(() -> {
                try {
                    start.await();
                    service.refreshToken("refresh");
                    successes.incrementAndGet();
                } catch (BizException ex) {
                    if (ex.getCode() == 401) rejections.incrementAndGet();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } finally {
                    finished.countDown();
                }
            });
            start.countDown();
            assertThat(finished.await(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }
        assertThat(successes.get()).isEqualTo(1);
        assertThat(rejections.get()).isEqualTo(9);
        verifyNoInteractions(values);
        verify(jwt, times(2)).generateToken(anyString(), anyMap(), any(Duration.class));
    }

    @Test
    void capacityRejectsNewReservationsWithoutEvictingLiveRevocationsAndCleansExpiry() {
        TokenService service = service(true);
        allowRefresh();
        Map<String, Instant> mirror = mirror(service);
        Instant future = Instant.now().plusSeconds(60);
        for (int i = 0; i < 100_000; i++) mirror.put("existing-" + i, future);
        assertThat(service.isBlacklisted("existing-0")).isTrue();
        assertUnavailable(() -> service.refreshToken("new"));
        assertUnavailable(() -> service.blacklist("new-logout"));
        assertThat(mirror).hasSize(100_000);
        assertThat(service.isBlacklisted("existing-0")).isTrue();
        service.blacklist("existing-0");
        verify(values).set("jwt:blacklist:existing-0", "1", ttl);
        verify(values, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
        assertNoMint();

        mirror.replaceAll((key, value) -> Instant.EPOCH);
        service.blacklist("fresh");
        assertThat(mirror).containsOnlyKeys("fresh");
        assertThat(service.isBlacklisted("existing-0")).isFalse();
        mirror.put("expired-read", Instant.EPOCH);
        assertThat(service.isBlacklisted("expired-read")).isFalse();
        assertThat(mirror).doesNotContainKey("expired-read");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Instant> mirror(TokenService service) {
        return (Map<String, Instant>) ReflectionTestUtils.getField(service, "fallbackBlacklist");
    }
}
