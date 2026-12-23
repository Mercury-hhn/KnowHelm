package com.example.learning.modules.dashboard.controller;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.dashboard.model.DashboardOverviewResponse;
import com.example.learning.modules.dashboard.service.DashboardService;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import com.example.learning.common.exception.BizException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;

/**
 * Dashboard Controller
 * 仪表板控制器 - 提供仪表板数据API
 */
@RestController
@RequestMapping("/api/dashboard")
@PreAuthorize("hasAuthority('STUDENT')")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @ModelAttribute
    public void disableResponseCaching(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleDashboardError(BizException error) {
        return ResponseEntity.status(error.getCode()).body(ApiResponse.error(error.getCode(), error.getMessage()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidParameter(MethodArgumentTypeMismatchException error) {
        return ResponseEntity.badRequest().body(ApiResponse.error(400, "参数格式不正确：" + error.getName()));
    }

    /**
     * 获取仪表板完整概览
     */
    @GetMapping("/overview")
    public ApiResponse<DashboardOverviewResponse> getDashboardOverview(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        DashboardOverviewResponse overview = dashboardService.getDashboardOverview(userId);
        return ApiResponse.ok(overview);
    }

    /**
     * 获取统计数据
     */
    @GetMapping("/stats")
    public ApiResponse<DashboardOverviewResponse.StatsData> getStats(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(dashboardService.getStats(userId));
    }

    /**
     * 获取今日课程
     */
    @GetMapping("/today-schedule")
    public ApiResponse<java.util.List<DashboardOverviewResponse.TodayCourseData>> getTodaySchedule(
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(dashboardService.getTodayCourses(userId));
    }

    /**
     * 获取待办事项
     */
    @GetMapping("/todos")
    public ApiResponse<java.util.List<DashboardOverviewResponse.TodoData>> getTodos(
            @RequestParam(defaultValue = "10") int limit, Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(dashboardService.getTodos(userId, limit));
    }

    /**
     * 获取图表数据
     */
    @GetMapping("/chart-data")
    public ApiResponse<DashboardOverviewResponse.ChartData> getChartData(@RequestParam(defaultValue = "7") int days, Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(dashboardService.getChartData(userId, days));
    }

    /**
     * 获取最近课程
     */
    @GetMapping("/recent-courses")
    public ApiResponse<java.util.List<DashboardOverviewResponse.RecentCourseData>> getRecentCourses(
            @RequestParam(defaultValue = "6") int limit, Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(dashboardService.getRecentCourses(userId, limit));
    }

    /**
     * 旧客户端兼容入口：拒绝首页伪完成，请使用作业提交流程
     */
    @PutMapping("/todos/{todoId}/complete")
    public ApiResponse<Void> completeTodo(
            @PathVariable Long todoId,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        dashboardService.completeTodo(userId, todoId);
        return ApiResponse.ok(null);
    }

    /**
     * 重新查询仪表板数据（当前无服务端缓存）
     */
    @PostMapping("/refresh")
    public ApiResponse<DashboardOverviewResponse> refreshDashboard(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        DashboardOverviewResponse overview = dashboardService.getDashboardOverview(userId);
        return ApiResponse.ok(overview);
    }
}
