package com.example.learning.test;

import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TestEnvironmentGuard {

    private static final Pattern JDBC_URL_PATTERN = Pattern.compile(
        "^jdbc:postgresql://(?<host>\\[[^]]+]|[^:/?#]+)(?::(?<port>\\d+))?/(?<database>[^?]+).*$");
    private static final Set<String> PROTECTED_DATABASES = Set.of("learning");

    private TestEnvironmentGuard() {
    }

    static void validate(Environment environment) {
        boolean allowRemoteServices = environment.getProperty(
            "test.environment.allow-remote-services", Boolean.class, false);
        boolean allowPrimaryDatabase = environment.getProperty(
            "test.environment.allow-primary-database", Boolean.class, false);

        validateDatasource(environment.getProperty("spring.datasource.url"), allowRemoteServices, allowPrimaryDatabase);
        validateRedis(environment.getProperty("spring.data.redis.host"), allowRemoteServices);
    }

    static void validateDatasource(String datasourceUrl, boolean allowRemoteServices, boolean allowPrimaryDatabase) {
        if (!StringUtils.hasText(datasourceUrl)) {
            throw new IllegalStateException("[TEST][ENV] spring.datasource.url 未配置");
        }
        Matcher matcher = JDBC_URL_PATTERN.matcher(datasourceUrl);
        if (!matcher.matches()) {
            throw new IllegalStateException("[TEST][ENV] 无法解析测试 JDBC URL: " + datasourceUrl);
        }

        String host = normalizeHost(matcher.group("host"));
        String database = normalizeDatabase(matcher.group("database"));
        if (!allowRemoteServices && !isLoopbackHost(host)) {
            throw new IllegalStateException(
                "[TEST][ENV] test profile 默认只允许连接本机 PostgreSQL，当前 host=" + host
                    + "。如需显式使用远端测试库，请设置 TEST_ALLOW_REMOTE_SERVICES=true。");
        }
        if (!allowPrimaryDatabase && PROTECTED_DATABASES.contains(database)) {
            throw new IllegalStateException(
                "[TEST][ENV] test profile 默认禁止连接主库 database=" + database
                    + "。请改用隔离库（如 learning_test / learning_smoke），"
                    + "如确需显式复用主库，请设置 TEST_ALLOW_PRIMARY_DATABASE=true。");
        }
    }

    static void validateRedis(String redisHost, boolean allowRemoteServices) {
        if (!StringUtils.hasText(redisHost)) {
            throw new IllegalStateException("[TEST][ENV] spring.data.redis.host 未配置");
        }
        String host = normalizeHost(redisHost);
        if (!allowRemoteServices && !isLoopbackHost(host)) {
            throw new IllegalStateException(
                "[TEST][ENV] test profile 默认只允许连接本机 Redis，当前 host=" + host
                    + "。如需显式使用远端测试服务，请设置 TEST_ALLOW_REMOTE_SERVICES=true。");
        }
    }

    private static String normalizeHost(String host) {
        String normalized = host == null ? "" : host.trim();
        if (normalized.startsWith("[") && normalized.endsWith("]") && normalized.length() > 2) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    private static String normalizeDatabase(String database) {
        return database == null ? "" : database.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean isLoopbackHost(String host) {
        return "localhost".equals(host) || "127.0.0.1".equals(host) || "::1".equals(host);
    }
}
