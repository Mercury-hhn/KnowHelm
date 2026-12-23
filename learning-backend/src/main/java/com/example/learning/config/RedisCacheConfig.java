package com.example.learning.config;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * 配置 Redis 缓存使用 JSON 序列化，支持多种缓存策略。
 *
 * 缓存名称说明:
 * - courses: 课程列表缓存，TTL 30分钟
 * - course: 单个课程详情，TTL 10分钟
 * - sections: 章节列表，TTL 15分钟
 * - user-profile: 用户画像，TTL 5分钟
 * - teacher-profile: 教师画像，TTL 5分钟
 * - stats: 统计数据，TTL 2分钟
 * - hot-courses: 热门课程，TTL 1小时
 * - search-results: 搜索结果，TTL 5分钟
 */
@Configuration
@Profile("!test")
@EnableCaching
public class RedisCacheConfig {

    // 缓存名称常量
    public static final String CACHE_COURSES = "courses";
    public static final String CACHE_COURSE = "course";
    public static final String CACHE_SECTIONS = "sections";
    public static final String CACHE_USER_PROFILE = "user-profile";
    public static final String CACHE_TEACHER_PROFILE = "teacher-profile";
    public static final String CACHE_STATS = "stats";
    public static final String CACHE_HOT_COURSES = "hot-courses";
    public static final String CACHE_SEARCH_RESULTS = "search-results";
    public static final String CACHE_KNOWLEDGE_GRAPH = "knowledge-graph";
    public static final String CACHE_LEARNING_PATH = "learning-path";
    public static final String CACHE_USER_STATUS = "userStatus"; // FUNC-004 FIX: 用户状态缓存

    @Bean
    @Primary
    public CacheManager redisCacheManager(RedisConnectionFactory connectionFactory) {
        ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json()
            .modules(new JavaTimeModule())
            .build();
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        // SECURITY-03 FIX: Keep polymorphic values behind an explicit application allow-list.
        // The fixed Object.class serializer preserves the runtime type needed by @Cacheable
        // methods (including MyBatis-Plus Page) without using GenericJackson's root resolver.
        BasicPolymorphicTypeValidator typeValidator = BasicPolymorphicTypeValidator.builder()
            .allowIfSubType("com.example.learning.modules.")
            .allowIfSubType(Page.class)
            .allowIfSubType("java.util.")  // Standard collections
            .allowIfSubType("java.time.")  // Date/time types
            .build();

        objectMapper.activateDefaultTypingAsProperty(
            typeValidator,
            ObjectMapper.DefaultTyping.NON_FINAL,
            "@class"
        );

        Jackson2JsonRedisSerializer<Object> serializer =
            new Jackson2JsonRedisSerializer<>(objectMapper, Object.class);
        
        // 默认缓存配置 (1小时 TTL)
        RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
            .serializeValuesWith(
                RedisSerializationContext.SerializationPair.fromSerializer(serializer)
            )
            .entryTtl(Duration.ofHours(1))
            .disableCachingNullValues();

        // 不同缓存的自定义TTL配置
        Map<String, RedisCacheConfiguration> cacheConfigurations = new HashMap<>();
        
        // 课程相关 - 中等TTL
        cacheConfigurations.put(CACHE_COURSES, createConfig(serializer, Duration.ofMinutes(30)));
        cacheConfigurations.put(CACHE_COURSE, createConfig(serializer, Duration.ofMinutes(10)));
        cacheConfigurations.put(CACHE_SECTIONS, createConfig(serializer, Duration.ofMinutes(15)));
        
        // 用户画像 - 短TTL (数据经常变化)
        cacheConfigurations.put(CACHE_USER_PROFILE, createConfig(serializer, Duration.ofMinutes(5)));
        cacheConfigurations.put(CACHE_TEACHER_PROFILE, createConfig(serializer, Duration.ofMinutes(5)));
        
        // 统计数据 - 非常短的TTL
        cacheConfigurations.put(CACHE_STATS, createConfig(serializer, Duration.ofMinutes(2)));
        
        // 热门课程 - 长TTL
        cacheConfigurations.put(CACHE_HOT_COURSES, createConfig(serializer, Duration.ofHours(1)));
        
        // 搜索结果 - 短TTL
        cacheConfigurations.put(CACHE_SEARCH_RESULTS, createConfig(serializer, Duration.ofMinutes(5)));
        
        // 知识图谱 - 中等TTL
        cacheConfigurations.put(CACHE_KNOWLEDGE_GRAPH, createConfig(serializer, Duration.ofMinutes(30)));
        
        // 学习路径 - 中等TTL
        cacheConfigurations.put(CACHE_LEARNING_PATH, createConfig(serializer, Duration.ofMinutes(15)));

        // FUNC-004 FIX: 用户状态缓存 - 5分钟TTL
        cacheConfigurations.put(CACHE_USER_STATUS, createConfig(serializer, Duration.ofMinutes(5)));

        return RedisCacheManager.builder(connectionFactory)
            .cacheDefaults(defaultConfig)
            .withInitialCacheConfigurations(cacheConfigurations)
            .enableStatistics()
            .build();
    }

    private RedisCacheConfiguration createConfig(Jackson2JsonRedisSerializer<Object> serializer, Duration ttl) {
        return RedisCacheConfiguration.defaultCacheConfig()
            .serializeValuesWith(
                RedisSerializationContext.SerializationPair.fromSerializer(serializer)
            )
            .entryTtl(ttl)
            .disableCachingNullValues();
    }
}

