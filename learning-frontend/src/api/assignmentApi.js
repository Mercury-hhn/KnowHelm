import http from "./http";

/** 作业列表 */
export const fetchAssignments = (params) =>
  http.get("/assignments/learning", { params });

/** 学生 - 我的作业 */
export const fetchLearningAssignments = (config = {}) =>
  http.get("/assignments/learning", config);

/** 作业详情 */
export const fetchAssignmentDetail = (id) => http.get(`/assignments/${id}`);

/** 提交作业 */
export const submitAssignment = (data, config = {}) =>
  http.post("/submissions", data, config);

/** 教师 - 作业列表 */
export const fetchTeachAssignments = (params) =>
  http.get("/assignments/teaching", { params });

/** 教师 - 创建作业 */
export const createAssignment = (data) => http.post("/assignments", data);

/** 教师 - 批改作业 */
export const gradeSubmission = (submissionId, data) =>
  http.put(`/submissions/${submissionId}/score`, data);
