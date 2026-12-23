/**
 * Dashboard API - 学习中心仪表板数据接口
 * Created: 2026-10-08
 */
import http from "./http";

/**
 * 获取仪表板总览数据
 * @returns {Promise} 包含统计、课程、待办、图表数据
 */
export function fetchDashboardOverview(config = {}) {
  return http.get("/api/dashboard/overview", config);
}

/**
 * 获取学习统计数据
 * @returns {Promise} 学习时长、作业、进度、排名等统计
 */
export function fetchLearningStats(config = {}) {
  return http.get("/api/dashboard/stats", config);
}

/**
 * 获取今日课程安排
 * @returns {Promise} 当前固定返回空列表；服务端尚无正式课表能力
 */
export function fetchTodaySchedule(config = {}) {
  return http.get("/api/dashboard/today-schedule", config);
}

/**
 * 获取待办事项列表
 * @param {Object} params - 查询参数
 * @param {number} params.limit - 返回条数限制，默认5
 * @returns {Promise} 待办事项列表，按截止时间排序
 */
export function fetchTodoList(params = { limit: 5 }, config = {}) {
  return http.get("/api/dashboard/todos", { ...config, params });
}

/**
 * 获取学习进度图表数据
 * @param {Object} params - 查询参数
 * @param {number} params.days - 统计天数，默认7
 * @returns {Promise} 图表数据（近N天学习时长、课程完成度分布）
 */
export function fetchProgressChartData(params = { days: 7 }, config = {}) {
  return http.get("/api/dashboard/chart-data", { ...config, params });
}

/**
 * 获取最近访问课程
 * @param {Object} params - 查询参数
 * @param {number} params.limit - 返回条数限制，默认8
 * @returns {Promise} 最近访问的课程列表
 */
export function fetchRecentCourses(params = { limit: 8 }, config = {}) {
  return http.get("/api/dashboard/recent-courses", { ...config, params });
}
