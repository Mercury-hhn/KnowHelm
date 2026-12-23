package com.example.learning.test;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestEnvironmentGuardTest {

    @Test
    void allowsLoopbackServicesByDefault() {
        MockEnvironment environment = baseEnvironment()
            .withProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/learning_test?currentSchema=public")
            .withProperty("spring.data.redis.host", "127.0.0.1");

        assertDoesNotThrow(() -> TestEnvironmentGuard.validate(environment));
    }

    @Test
    void rejectsRemoteDatabaseByDefault() {
        MockEnvironment environment = baseEnvironment()
            .withProperty("spring.datasource.url", "jdbc:postgresql://172.24.47.130:5432/learning_test?currentSchema=public");

        assertThrows(IllegalStateException.class, () -> TestEnvironmentGuard.validate(environment));
    }

    @Test
    void rejectsRemoteRedisByDefault() {
        MockEnvironment environment = baseEnvironment()
            .withProperty("spring.data.redis.host", "172.24.47.130");

        assertThrows(IllegalStateException.class, () -> TestEnvironmentGuard.validate(environment));
    }

    @Test
    void allowsRemoteServicesWhenExplicitlyEnabled() {
        MockEnvironment environment = baseEnvironment()
            .withProperty("spring.datasource.url", "jdbc:postgresql://172.24.47.130:5432/learning_test?currentSchema=public")
            .withProperty("spring.data.redis.host", "172.24.47.130")
            .withProperty("test.environment.allow-remote-services", "true");

        assertDoesNotThrow(() -> TestEnvironmentGuard.validate(environment));
    }

    @Test
    void rejectsPrimaryDatabaseByDefault() {
        MockEnvironment environment = baseEnvironment()
            .withProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/learning?currentSchema=public");

        assertThrows(IllegalStateException.class, () -> TestEnvironmentGuard.validate(environment));
    }

    @Test
    void allowsPrimaryDatabaseWhenExplicitlyEnabled() {
        MockEnvironment environment = baseEnvironment()
            .withProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/learning?currentSchema=public")
            .withProperty("test.environment.allow-primary-database", "true");

        assertDoesNotThrow(() -> TestEnvironmentGuard.validate(environment));
    }

    private MockEnvironment baseEnvironment() {
        return new MockEnvironment()
            .withProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/learning_test?currentSchema=public")
            .withProperty("spring.data.redis.host", "localhost");
    }
}
