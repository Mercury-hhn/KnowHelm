package com.example.learning.benchmark;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * API 性能基准测试
 * 验证关键 API 的响应时间符合预期
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("benchmark")
@DisplayName("API 性能基准测试")
public class ApiBenchmarkTest {

    @Autowired
    private MockMvc mockMvc;

    // 响应时间阈值（毫秒）
    private static final long FAST_API_THRESHOLD = 100;      // 快速 API < 100ms
    private static final long NORMAL_API_THRESHOLD = 500;    // 普通 API < 500ms
    private static final long SLOW_API_THRESHOLD = 2000;     // 慢速 API < 2000ms

    @Test
    @DisplayName("课程列表 API 响应时间 < 500ms")
    void benchmarkCourseList() throws Exception {
        long startTime = System.currentTimeMillis();
        
        MvcResult result = mockMvc.perform(get("/api/courses")
                .contentType(MediaType.APPLICATION_JSON))
            .andReturn();
        
        long responseTime = System.currentTimeMillis() - startTime;
        
        System.out.printf("[Benchmark] GET /api/courses: %dms%n", responseTime);
        assertTrue(responseTime < NORMAL_API_THRESHOLD, 
            String.format("课程列表 API 响应时间 %dms 超过阈值 %dms", responseTime, NORMAL_API_THRESHOLD));
    }

    @Test
    @DisplayName("用户统计 API 响应时间 < 500ms")
    void benchmarkUserStats() throws Exception {
        long startTime = System.currentTimeMillis();
        
        mockMvc.perform(get("/api/stats/me")
                .contentType(MediaType.APPLICATION_JSON))
            .andReturn();
        
        long responseTime = System.currentTimeMillis() - startTime;
        
        System.out.printf("[Benchmark] GET /api/stats/me: %dms%n", responseTime);
        assertTrue(responseTime < NORMAL_API_THRESHOLD,
            String.format("用户统计 API 响应时间 %dms 超过阈值 %dms", responseTime, NORMAL_API_THRESHOLD));
    }

    @Test
    @DisplayName("教师报表 API 响应时间 < 2000ms")
    void benchmarkTeacherReport() throws Exception {
        long startTime = System.currentTimeMillis();
        
        mockMvc.perform(get("/api/stats/teacher/report")
                .param("start", "2024-01-01")
                .param("end", "2024-12-31")
                .contentType(MediaType.APPLICATION_JSON))
            .andReturn();
        
        long responseTime = System.currentTimeMillis() - startTime;
        
        System.out.printf("[Benchmark] GET /api/stats/teacher/report: %dms%n", responseTime);
        assertTrue(responseTime < SLOW_API_THRESHOLD,
            String.format("教师报表 API 响应时间 %dms 超过阈值 %dms", responseTime, SLOW_API_THRESHOLD));
    }

    @Test
    @DisplayName("通知列表 API 响应时间 < 500ms")
    void benchmarkNotifications() throws Exception {
        long startTime = System.currentTimeMillis();
        
        mockMvc.perform(get("/api/notifications")
                .contentType(MediaType.APPLICATION_JSON))
            .andReturn();
        
        long responseTime = System.currentTimeMillis() - startTime;
        
        System.out.printf("[Benchmark] GET /api/notifications: %dms%n", responseTime);
        assertTrue(responseTime < NORMAL_API_THRESHOLD,
            String.format("通知列表 API 响应时间 %dms 超过阈值 %dms", responseTime, NORMAL_API_THRESHOLD));
    }

    @Test
    @DisplayName("推荐内容 API 响应时间 < 500ms")
    void benchmarkRecommendations() throws Exception {
        long startTime = System.currentTimeMillis();
        
        mockMvc.perform(get("/api/recommend/home")
                .contentType(MediaType.APPLICATION_JSON))
            .andReturn();
        
        long responseTime = System.currentTimeMillis() - startTime;
        
        System.out.printf("[Benchmark] GET /api/recommend/home: %dms%n", responseTime);
        assertTrue(responseTime < NORMAL_API_THRESHOLD,
            String.format("推荐内容 API 响应时间 %dms 超过阈值 %dms", responseTime, NORMAL_API_THRESHOLD));
    }

    @Test
    @DisplayName("健康检查 API 响应时间 < 100ms")
    void benchmarkHealthCheck() throws Exception {
        long startTime = System.currentTimeMillis();
        
        mockMvc.perform(get("/actuator/health")
                .contentType(MediaType.APPLICATION_JSON))
            .andReturn();
        
        long responseTime = System.currentTimeMillis() - startTime;
        
        System.out.printf("[Benchmark] GET /actuator/health: %dms%n", responseTime);
        assertTrue(responseTime < FAST_API_THRESHOLD,
            String.format("健康检查 API 响应时间 %dms 超过阈值 %dms", responseTime, FAST_API_THRESHOLD));
    }

    @Test
    @DisplayName("批量请求压力测试 (10次)")
    void benchmarkBatchRequests() throws Exception {
        int iterations = 10;
        long totalTime = 0;
        
        for (int i = 0; i < iterations; i++) {
            long startTime = System.currentTimeMillis();
            mockMvc.perform(get("/api/courses").contentType(MediaType.APPLICATION_JSON)).andReturn();
            totalTime += System.currentTimeMillis() - startTime;
        }
        
        long avgTime = totalTime / iterations;
        System.out.printf("[Benchmark] GET /api/courses x%d: avg=%dms, total=%dms%n", 
            iterations, avgTime, totalTime);
        
        assertTrue(avgTime < NORMAL_API_THRESHOLD,
            String.format("批量请求平均响应时间 %dms 超过阈值 %dms", avgTime, NORMAL_API_THRESHOLD));
    }
}
