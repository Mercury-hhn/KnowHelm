import http from "./http";

const toFiniteNumber = (value) => {
  const number = Number(value);
  return Number.isFinite(number) ? number : null;
};

const firstFiniteNumber = (...values) => {
  for (const value of values) {
    const number = toFiniteNumber(value);
    if (number != null) {
      return number;
    }
  }
  return null;
};

const firstNonEmptyText = (...values) => {
  for (const value of values) {
    if (typeof value === "string" && value.trim()) {
      return value.trim();
    }
  }
  return "";
};

export const normalizeCourseMasterySummary = (payload) => {
  const source =
    payload?.summary || payload?.mastery || payload?.data || payload || {};
  const counts = source?.counts || source?.statistics || source?.stats || {};

  const masteredCount = firstFiniteNumber(
    source.masteredCount,
    source.masteredNodes,
    source.completedCount,
    source.completedNodes,
    counts.mastered,
    counts.completed,
  );
  const pendingCount = firstFiniteNumber(
    source.pendingCount,
    source.pendingNodes,
    source.unmasteredCount,
    source.remainingCount,
    counts.pending,
    counts.unmastered,
    counts.remaining,
  );
  const totalCount =
    firstFiniteNumber(
      source.totalCount,
      source.totalNodes,
      source.nodeCount,
      counts.total,
      counts.nodes,
    ) ??
    (masteredCount != null || pendingCount != null
      ? Number(masteredCount || 0) + Number(pendingCount || 0)
      : null);
  const masteryPercentRaw = firstFiniteNumber(
    source.masteryPercent,
    source.masteryRate,
    source.percent,
    source.progress,
    counts.masteryPercent,
    counts.masteryRate,
  );
  const masteryPercent =
    masteryPercentRaw != null
      ? Math.max(0, Math.min(100, Math.round(masteryPercentRaw)))
      : totalCount
        ? Math.round((Number(masteredCount || 0) / Number(totalCount)) * 100)
        : null;
  const weakCount = firstFiniteNumber(
    source.weakCount,
    source.weakNodes,
    source.weakPointCount,
    source.unstableCount,
    counts.weak,
    counts.unstable,
  );
  const updatedAt = firstNonEmptyText(
    source.updatedAt,
    source.lastUpdatedAt,
    source.refreshTime,
    source.generatedAt,
  );
  const level = firstNonEmptyText(
    source.levelLabel,
    source.level,
    source.masteryLevel,
    source.stageLabel,
  );
  const summaryText = firstNonEmptyText(
    source.summary,
    source.description,
    source.message,
    source.advice,
  );

  const hasVisibleData = [
    masteryPercent,
    masteredCount,
    totalCount,
    pendingCount,
    weakCount,
  ].some((value) => value != null);

  if (!hasVisibleData && !updatedAt && !level && !summaryText) {
    return null;
  }

  return {
    masteryPercent,
    masteredCount,
    pendingCount,
    totalCount,
    weakCount,
    updatedAt,
    level,
    summaryText,
  };
};

/** 推荐 - 首页推荐课程 */
export const fetchHomeRecommendations = () => http.get("/recommend/home");

/** 推荐 - AI 重排 */
export const rerankCourses = (candidates, scene) =>
  http.post("/ai/recommend/rerank", { candidates, scene });

/** 排行榜 - 全局排行 */
export const fetchGlobalLeaderboard = (params) =>
  http.get("/leaderboard/global", { params });

/** 排行榜 - 班级排行 */
export const fetchClassLeaderboard = (classId, params) =>
  http.get(`/leaderboard/class/${classId}`, { params });

/** 排行榜 - 课程排行 */
export const fetchCourseLeaderboard = (courseId, params) =>
  http.get(`/leaderboard/course/${courseId}`, { params });

/** 排行榜 - 学习热力图 */
export const fetchHeatmap = (year) =>
  http.get("/stats/heatmap", { params: { year } });

/** 排行榜 - 知识雷达 */
export const fetchKnowledgeRadar = (courseId) =>
  http.get("/stats/knowledge-radar", { params: { courseId } });

/** 导出 - 学生学习报告 */
export const exportStudentReport = (period) =>
  http.get("/export/student/report", {
    params: { period },
    responseType: "blob",
  });

/** 导出 - 教师教学报告 */
export const exportTeacherReport = (period) =>
  http.get("/export/teacher/report", {
    params: { period },
    responseType: "blob",
  });

/** 导出 - CSV 分析数据 */
export const exportAnalyticsCSV = (start, end) =>
  http.get("/export/analytics", {
    params: { start, end },
    responseType: "blob",
  });

/** 导出 - 学生学习分析 CSV */
export const exportStudentAnalyticsCSV = (start, end) =>
  http.get("/export/student/analytics", {
    params: { start, end },
    responseType: "blob",
  });

/** CMS - 课程留言列表 */
export const fetchCourseComments = (courseId, params, config = {}) =>
  http.get(`/courses/${courseId}/comments`, { ...config, params });

/** CMS - 发布留言 */
export const addCourseComment = (courseId, content) =>
  http.post(`/courses/${courseId}/comments`, { content });

/** CMS - 删除留言 */
export const deleteCourseComment = (courseId, commentId) =>
  http.delete(`/courses/${courseId}/comments/${commentId}`);

/** CMS - 获取课程评分 */
export const fetchCourseRating = (courseId, config = {}) =>
  http.get(`/courses/${courseId}/rating`, config);

/** CMS - 提交课程评分 */
export const submitCourseRating = (courseId, score) =>
  http.post(`/courses/${courseId}/rating`, { score });

/** CMS - 公告列表 */
export const fetchNotices = () => http.get("/notices");

/** CMS - 发布公告 */
export const addNotice = (title, content, priority) =>
  http.post("/notices", { title, content, priority });

/** 引导学习 - 获取知识点 */
export const fetchKnowledgePoints = (sectionId, maxPoints = 5) =>
  http.get("/guided-learning/knowledge-points", {
    params: { sectionId, maxPoints },
  });

/** 引导学习 - 生成讲解 */
export const generateExplanation = (knowledgePointName, sectionId) =>
  http.post("/guided-learning/explanation", { knowledgePointName, sectionId });

/** 引导学习 - 生成总结 */
export const generateSummary = (sectionId, learnedPoints, studyMinutes) =>
  http.post("/guided-learning/summary", {
    sectionId,
    learnedPoints,
    studyMinutes,
  });

/** 学习 - 课程掌握度摘要（新接口预留，静默容错） */
export const fetchCourseMasterySummary = async (courseId) => {
  if (!courseId) {
    return null;
  }

  try {
    const response = await http.get(`/api/learn/mastery/course/${courseId}`, {
      silentHttpError: true,
    });
    return normalizeCourseMasterySummary(
      response?.data?.data ?? response?.data,
    );
  } catch (error) {
    return null;
  }
};
