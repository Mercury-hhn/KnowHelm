package com.example.learning.modules.learn;

import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.builder.annotation.MapperAnnotationBuilder;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class StudySessionSqlContractTest {
    @Test void durationQueriesRenderThroughMybatisWithoutWallClockFallback() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        new MapperAnnotationBuilder(configuration, StudySessionMapper.class).parse();
        Map<String, Object> parameters = Map.of("userId", 1L, "courseId", 10L,
            "userIds", List.of(1L, 2L), "courseIds", List.of(10L),
            "start", LocalDateTime.of(2026, 9, 1, 0, 0), "end", LocalDateTime.of(2026, 10, 1, 0, 0));
        int durationQueries = 0;
        for (var method : StudySessionMapper.class.getDeclaredMethods()) {
            if (method.getAnnotation(Select.class) == null || method.getName().startsWith("lock")) continue;
            String sql = configuration.getMappedStatement(StudySessionMapper.class.getName() + "." + method.getName())
                .getBoundSql(parameters).getSql().replaceAll("\\s+", " ");
            assertFalse(sql.contains("NOW()"), method.getName());
            assertFalse(sql.contains("EXTRACT(EPOCH"), method.getName());
            assertTrue(sql.contains("status <> 'CANCELLED'"), method.getName());
            if (sql.contains("COUNT(DISTINCT") || method.getName().equals("findActiveCourseIds")) {
                assertTrue(sql.contains("duration_seconds > 0"), method.getName());
            } else {
                durationQueries++;
                assertTrue(sql.contains("GREATEST(0, LEAST(14400, COALESCE(duration_seconds, 0)))"), method.getName());
            }
        }
        assertEquals(10, durationQueries);
    }

    @Test void lockingQueriesDoNotReuseCachedResults() throws Exception {
        for (String name : List.of("lockStudyUser", "lockSession")) {
            var method = name.equals("lockStudyUser")
                ? StudySessionMapper.class.getMethod(name, Long.class)
                : StudySessionMapper.class.getMethod(name, Long.class, Long.class);
            String expectedLock = name.equals("lockStudyUser") ? "FOR NO KEY UPDATE" : "FOR UPDATE";
            assertTrue(String.join(" ", method.getAnnotation(Select.class).value()).contains(expectedLock));
            if (name.equals("lockSession")) {
                assertTrue(String.join(" ", method.getAnnotation(Select.class).value()).contains("user_id = #{userId}"));
            }
            Options options = method.getAnnotation(Options.class);
            assertFalse(options.useCache());
            assertEquals(Options.FlushCachePolicy.TRUE, options.flushCache());
        }
    }
}
