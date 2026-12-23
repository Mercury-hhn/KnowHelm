import dayjs from "dayjs";

const LOCAL_DATE_TIME_FORMAT = "YYYY-MM-DDTHH:mm:ss";

const TYPE_LABELS = {
  ALERT_COMPLETION: {
    "zh-CN": "完成率告警",
    "en-US": "Completion Alert",
  },
  ALERT_CONFIG: {
    "zh-CN": "告警阈值配置",
    "en-US": "Alert Threshold Update",
  },
  ALERT_RISK: {
    "zh-CN": "风险告警",
    "en-US": "Risk Alert",
  },
  ASSIGNMENT_CREATED: {
    "zh-CN": "作业创建",
    "en-US": "Assignment Created",
  },
  ASSIGNMENT_DEADLINE: {
    "zh-CN": "作业截止提醒",
    "en-US": "Assignment Deadline",
  },
  ASSIGNMENT_DELETED: {
    "zh-CN": "作业删除",
    "en-US": "Assignment Deleted",
  },
  ASSIGNMENT_PENDING: {
    "zh-CN": "待批改作业",
    "en-US": "Pending Grading",
  },
  ASSIGNMENT_UPDATED: {
    "zh-CN": "作业更新",
    "en-US": "Assignment Updated",
  },
  NOTICE_PUBLISHED: {
    "zh-CN": "公告发布",
    "en-US": "Notice Published",
  },
  NOTICE_UPDATED: {
    "zh-CN": "公告更新",
    "en-US": "Notice Updated",
  },
  COURSE_UPDATED: {
    "zh-CN": "课程更新",
    "en-US": "Course Updated",
  },
  COURSE_CREATED: {
    "zh-CN": "课程创建",
    "en-US": "Course Created",
  },
  RESOURCE_UPLOADED: {
    "zh-CN": "资源上传",
    "en-US": "Resource Uploaded",
  },
  RESOURCE_UPDATED: {
    "zh-CN": "资源更新",
    "en-US": "Resource Updated",
  },
  USER_CREATED: {
    "zh-CN": "用户创建",
    "en-US": "User Created",
  },
  USER_UPDATED: {
    "zh-CN": "用户更新",
    "en-US": "User Updated",
  },
  USER_STATUS_CHANGED: {
    "zh-CN": "用户状态变更",
    "en-US": "User Status Changed",
  },
  ROLE_ASSIGNED: {
    "zh-CN": "角色分配",
    "en-US": "Role Assigned",
  },
  CONTENT_REVIEWED: {
    "zh-CN": "内容审核",
    "en-US": "Content Reviewed",
  },
  CLASS_UPDATED: {
    "zh-CN": "班级更新",
    "en-US": "Class Updated",
  },
  LOGIN_AUDIT: {
    "zh-CN": "登录审计",
    "en-US": "Login Audit",
  },
  SYSTEM_CONFIG_UPDATED: {
    "zh-CN": "系统配置更新",
    "en-US": "System Config Updated",
  },
};

const TYPE_SUMMARIES = {
  ALERT_COMPLETION: {
    "zh-CN": "当前作业或课程完成率低于告警阈值，请优先查看未完成学生。",
    "en-US":
      "Completion is below the configured threshold. Review pending learners first.",
  },
  ALERT_RISK: {
    "zh-CN": "风险比例超过告警阈值，请及时复核风险学生和课程进度。",
    "en-US":
      "Risk ratio exceeds the configured threshold. Review at-risk learners.",
  },
  ALERT_CONFIG: {
    "zh-CN": "告警阈值或监控范围已更新。",
    "en-US": "Alert threshold or monitoring scope was updated.",
  },
  ASSIGNMENT_CREATED: {
    "zh-CN": "教师发布了新的课程作业。",
    "en-US": "A new assignment was published.",
  },
  ASSIGNMENT_UPDATED: {
    "zh-CN": "作业内容、截止时间或评分设置已更新。",
    "en-US": "Assignment content, deadline, or grading settings were updated.",
  },
  ASSIGNMENT_DELETED: {
    "zh-CN": "作业已被删除，相关提交记录需保留审计。",
    "en-US": "Assignment was deleted; submission audit records remain.",
  },
  RESOURCE_UPLOADED: {
    "zh-CN": "课程资源已上传并进入资源库。",
    "en-US": "A course resource was uploaded to the repository.",
  },
  RESOURCE_UPDATED: {
    "zh-CN": "课程资源信息或归属关系已更新。",
    "en-US": "Course resource metadata or binding was updated.",
  },
};

export const KNOWN_ADMIN_ACTIVITY_TYPES = Object.keys(TYPE_LABELS);

const resolveLocale = () => {
  if (typeof window === "undefined") {
    return "zh-CN";
  }
  const saved = window.localStorage?.getItem("locale");
  if (saved) {
    return saved === "en" ? "en-US" : saved;
  }
  const browserLocale =
    window.navigator?.language || window.navigator?.languages?.[0] || "zh-CN";
  return browserLocale.startsWith("en") ? "en-US" : "zh-CN";
};

const formatFallbackLabel = (type = "") =>
  type
    .split("_")
    .filter(Boolean)
    .map((part) => part.charAt(0) + part.slice(1).toLowerCase())
    .join(" ");

const pickLabel = (labels, fallback) => {
  if (!labels) {
    return fallback;
  }
  const locale = resolveLocale();
  return labels[locale] || labels["zh-CN"] || fallback;
};

const isAsciiHeadline = (value = "") =>
  /[A-Za-z]/.test(value) && /^[ -~\s:;,.!?'"()_\-/&]+$/.test(value);

export const normalizeAdminActivityLog = (record = {}) => ({
  id: record?.id ?? null,
  classId: record?.classId ?? null,
  className: record?.className || "",
  courseId: record?.courseId ?? null,
  courseTitle: record?.courseTitle || "",
  userId: record?.userId ?? null,
  userName: record?.userName || "",
  activityType: record?.activityType || "",
  title: record?.title || "",
  summary: record?.summary || "",
  importance: Number.isFinite(record?.importance) ? record.importance : 0,
  payload: record?.payload || "",
  occurredAt: record?.occurredAt || record?.createdAt || "",
});

export const normalizeAdminActivityPage = (payload = {}) => {
  const records = Array.isArray(payload?.records)
    ? payload.records.map(normalizeAdminActivityLog)
    : [];
  return {
    records,
    total: Number(payload?.total) || records.length,
    page: Number(payload?.page) || 1,
    size: Number(payload?.size) || records.length,
  };
};

export const buildAdminActivityRangeParams = (range) => {
  if (!Array.isArray(range) || range.length !== 2 || !range[0] || !range[1]) {
    return {};
  }
  return {
    start: dayjs(range[0]).startOf("day").format(LOCAL_DATE_TIME_FORMAT),
    end: dayjs(range[1]).endOf("day").format(LOCAL_DATE_TIME_FORMAT),
  };
};

export const getAdminActivityTypeLabel = (type = "") =>
  pickLabel(
    TYPE_LABELS[type],
    formatFallbackLabel(type) ||
      (resolveLocale() === "en-US" ? "Audit Record" : "平台审计记录"),
  );

export const getAdminActivityTagType = (type = "") => {
  if (type.startsWith("ALERT_")) {
    return "danger";
  }
  if (type.startsWith("ASSIGNMENT_")) {
    return "primary";
  }
  return "info";
};

export const getAdminActivityHeadline = (record = {}) => {
  const normalized = normalizeAdminActivityLog(record);
  const locale = resolveLocale();
  const hasKnownType = Boolean(TYPE_LABELS[normalized.activityType]);
  if (
    hasKnownType &&
    locale === "zh-CN" &&
    normalized.title &&
    isAsciiHeadline(normalized.title)
  ) {
    return getAdminActivityTypeLabel(normalized.activityType);
  }
  if (normalized.title) return normalized.title;
  if (normalized.summary) {
    const trimmed = normalized.summary.trim();
    return trimmed.length > 28 ? `${trimmed.slice(0, 28)}…` : trimmed;
  }
  return getAdminActivityTypeLabel(normalized.activityType);
};

export const getAdminActivitySummary = (record = {}) => {
  const normalized = normalizeAdminActivityLog(record);
  const locale = resolveLocale();
  if (
    locale === "zh-CN" &&
    normalized.summary &&
    isAsciiHeadline(normalized.summary)
  ) {
    return pickLabel(
      TYPE_SUMMARIES[normalized.activityType],
      getAdminActivityTypeLabel(normalized.activityType),
    );
  }
  return (
    normalized.summary ||
    pickLabel(
      TYPE_SUMMARIES[normalized.activityType],
      locale === "en-US"
        ? "This record has no detailed description. Review the timestamp, scope, and actor before taking action."
        : "这条记录没有提供详细说明，请结合时间、范围和操作人复核。",
    )
  );
};

export const getAdminActivityContext = (record = {}) =>
  [record?.className, record?.courseTitle, record?.userName]
    .filter(Boolean)
    .join(" / ");
