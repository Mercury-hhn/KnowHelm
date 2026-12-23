package com.example.learning.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LoginRateLimiterTest {

    @Test
    void fallsBackToMemoryWhenRedisBeanMissing() {
        LoginRateLimiter limiter = new LoginRateLimiter(emptyProvider());

        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("student_demo", "127.0.0.1");
        }

        assertTrue(limiter.isBlocked("student_demo", "127.0.0.1"));
        assertTrue(limiter.getRemainingLockSeconds("student_demo") > 0);

        limiter.clearFailures("student_demo", "127.0.0.1");

        assertFalse(limiter.isBlocked("student_demo", "127.0.0.1"));
    }

    @Test
    void fallsBackToMemoryWhenRedisUnavailable() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(ops);
        when(ops.get(anyString())).thenThrow(new DataAccessResourceFailureException("redis down"));
        when(ops.increment(anyString())).thenThrow(new DataAccessResourceFailureException("redis down"));
        when(redisTemplate.getExpire(anyString())).thenThrow(new DataAccessResourceFailureException("redis down"));
        doThrow(new DataAccessResourceFailureException("redis down")).when(redisTemplate).delete(anyString());
        when(redisTemplate.expire(anyString(), any())).thenThrow(new DataAccessResourceFailureException("redis down"));

        LoginRateLimiter limiter = new LoginRateLimiter(providerOf(redisTemplate));

        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("student_demo", "127.0.0.1");
        }

        assertTrue(limiter.isBlocked("student_demo", "127.0.0.1"));
        assertTrue(limiter.getRemainingLockSeconds("student_demo") > 0);
    }

    private ObjectProvider<StringRedisTemplate> emptyProvider() {
        return new ObjectProvider<>() {
            @Override
            public StringRedisTemplate getObject(Object... args) {
                return null;
            }

            @Override
            public StringRedisTemplate getIfAvailable() {
                return null;
            }

            @Override
            public StringRedisTemplate getIfUnique() {
                return null;
            }

            @Override
            public StringRedisTemplate getObject() {
                return null;
            }
        };
    }

    private ObjectProvider<StringRedisTemplate> providerOf(StringRedisTemplate redisTemplate) {
        return new ObjectProvider<>() {
            @Override
            public StringRedisTemplate getObject(Object... args) {
                return redisTemplate;
            }

            @Override
            public StringRedisTemplate getIfAvailable() {
                return redisTemplate;
            }

            @Override
            public StringRedisTemplate getIfUnique() {
                return redisTemplate;
            }

            @Override
            public StringRedisTemplate getObject() {
                return redisTemplate;
            }
        };
    }
}
