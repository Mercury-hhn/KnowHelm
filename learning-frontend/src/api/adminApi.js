import http from "./http";

/** 管理后台 - 仪表盘统计 */
export const fetchDashboardStats = () => http.get("/admin/stats");

/** 管理后台 - 用户列表 */
export const fetchUsers = (params) => http.get("/admin/users", { params });

/** 管理后台 - 修改用户角色 */
export const updateUserRole = (userId, role) =>
  http.put(`/admin/users/${userId}/role`, { role });

/** 管理后台 - 禁用/启用用户 */
export const toggleUserStatus = (userId, enabled) =>
  http.put(`/admin/users/${userId}/status`, { enabled });

/** 管理后台 - 课程列表 */
export const fetchAdminCourses = (params, config = {}) =>
  http.get("/admin/courses", { ...config, params });

/** 管理后台 - 班级列表 */
export const fetchAdminClasses = (params) =>
  http.get("/admin/classes", { params });

/** 管理后台 - 系统日志 */
export const fetchLogs = (params) => http.get("/admin/logs", { params });

/** 管理后台 - 系统设置 */
export const fetchSettings = () => http.get("/admin/settings");
export const updateSettings = (data) => http.put("/admin/settings", data);
