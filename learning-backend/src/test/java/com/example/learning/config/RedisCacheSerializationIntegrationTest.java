package com.example.learning.config;

import com.example.learning.modules.dashboard.model.DashboardOverviewResponse;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.recommend.model.CourseSummary;
import com.fasterxml.jackson.databind.exc.InvalidTypeIdException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.serializer.SerializationException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runtime Redis verification for the cache serializer's type allow-list. */
class RedisCacheSerializationIntegrationTest {

    private LettuceConnectionFactory connectionFactory;
    private CacheManager cacheManager;
    private final List<byte[]> ownedKeys = new ArrayList<>();

    @BeforeEach
    void connectToIsolatedRedis() {
        int port = Integer.parseInt(System.getenv().getOrDefault("TEST_REDIS_PORT", "56380"));
        if (port != 56380) {
            throw new IllegalStateException("This probe must use isolated Redis port 56380");
        }
        connectionFactory = new LettuceConnectionFactory("localhost", port);
        connectionFactory.afterPropertiesSet();
        cacheManager = new RedisCacheConfig().redisCacheManager(connectionFactory);
    }

    @AfterEach
    void closeRedis() {
        if (connectionFactory != null) {
            try (RedisConnection connection = connectionFactory.getConnection()) {
                ownedKeys.forEach(connection::del);
            } finally {
                connectionFactory.destroy();
            }
        }
    }

    @Test
    void roundTripsAllowedApplicationValuesThroughRedis() {
        Cache cache = cacheManager.getCache(RedisCacheConfig.CACHE_COURSES);
        assertThat(cache).isNotNull();

        DashboardOverviewResponse.StatsData expected = DashboardOverviewResponse.StatsData.builder()
            .studyHours(2.5)
            .pendingAssignments(3)
            .courseProgress(70.0)
            .ranking(2)
            .build();
        String key = ownKey(RedisCacheConfig.CACHE_COURSES);
        cache.put(key, expected);

        Object value = cache.get(key).get();
        assertThat(value).isInstanceOf(DashboardOverviewResponse.StatsData.class);
        DashboardOverviewResponse.StatsData actual = (DashboardOverviewResponse.StatsData) value;
        assertThat(actual.getStudyHours()).isEqualTo(2.5);
        assertThat(actual.getPendingAssignments()).isEqualTo(3);
        assertThat(actual.getCourseProgress()).isEqualTo(70.0);
        assertThat(actual.getRanking()).isEqualTo(2);
    }

    @Test
    void roundTripsActualCoursePaginationAndRecommendationContainers() {
        Course course = new Course();
        course.setId(71L);
        course.setTitle("Redis course cache probe");
        course.setCreatedAt(LocalDateTime.of(2026, 10, 16, 9, 30));
        Page<Course> page = Page.of(2, 10, 21);
        page.setRecords(List.of(course));
        Cache courses = cacheManager.getCache(RedisCacheConfig.CACHE_COURSES);
        String pageKey = ownKey(RedisCacheConfig.CACHE_COURSES);
        courses.put(pageKey, page);

        Page<?> restored = (Page<?>) courses.get(pageKey).get();
        assertThat(restored.getCurrent()).isEqualTo(2);
        assertThat(restored.getSize()).isEqualTo(10);
        assertThat(restored.getTotal()).isEqualTo(21);
        assertThat(restored.getRecords()).hasSize(1);
        assertThat(restored.getRecords().get(0)).isInstanceOf(Course.class);
        Course restoredCourse = (Course) restored.getRecords().get(0);
        assertThat(restoredCourse.getId()).isEqualTo(course.getId());
        assertThat(restoredCourse.getCreatedAt()).isEqualTo(course.getCreatedAt());

        CourseSummary summary = new CourseSummary(71L, "Probe", null, null, "java", 1, 2,
            null, false, 1.0, 1.0, null, List.of("java"));
        Map<String, List<CourseSummary>> recommendations = new HashMap<>();
        recommendations.put("hot", List.of(summary).stream().toList());
        recommendations.put("byTags", List.of());
        Cache recommend = cacheManager.getCache("recommend");
        String recommendationKey = ownKey("recommend");
        recommend.put(recommendationKey, recommendations);
        assertThat(recommend.get(recommendationKey).get()).isEqualTo(recommendations);

        Cache status = cacheManager.getCache(RedisCacheConfig.CACHE_USER_STATUS);
        String statusKey = ownKey(RedisCacheConfig.CACHE_USER_STATUS);
        status.put(statusKey, true);
        assertThat(status.get(statusKey, Boolean.class)).isTrue();
    }

    @Test
    void rejectsRootObjectAndWrapperTypesOutsideTheAllowList() {
        Cache cache = cacheManager.getCache(RedisCacheConfig.CACHE_COURSES);
        for (String payload : List.of(
                "{\"@class\":\"org.springframework.cache.support.NullValue\"}",
                "[\"java.io.File\",\"/tmp/blocked\"]")) {
            String key = ownKey(RedisCacheConfig.CACHE_COURSES);
            try (RedisConnection connection = connectionFactory.getConnection()) {
                connection.set(ownedKeys.get(ownedKeys.size() - 1), payload.getBytes(StandardCharsets.UTF_8));
            }
            assertThatThrownBy(() -> cache.get(key))
                .isInstanceOf(SerializationException.class)
                .hasRootCauseInstanceOf(InvalidTypeIdException.class)
                .hasMessageContaining("PolymorphicTypeValidator");
        }
    }

    private String ownKey(String cacheName) {
        String key = "serializer-probe:" + UUID.randomUUID();
        RedisCacheManager manager = (RedisCacheManager) cacheManager;
        String prefix = manager.getCacheConfigurations().getOrDefault(cacheName,
            manager.getCacheConfigurations().get(RedisCacheConfig.CACHE_COURSES)).getKeyPrefixFor(cacheName);
        ownedKeys.add((prefix + key).getBytes(StandardCharsets.UTF_8));
        return key;
    }
}
