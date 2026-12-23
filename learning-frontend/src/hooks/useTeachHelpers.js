/**
 * 共享工具函数
 * 从 Teach.vue 提取的通用辅助函数
 */

/**
 * 格式化日期时间
 * @param {string|Date} value - 日期值
 * @returns {string} 格式化后的日期字符串 (YYYY-MM-DD HH:mm)
 */
export function formatDate(value) {
  if (!value) return "";
  if (typeof value === "string") {
    return value.replace("T", " ").slice(0, 16);
  }
  if (value instanceof Date) {
    return value.toISOString().replace("T", " ").slice(0, 16);
  }
  return "";
}

/**
 * 格式化日期时间(更详细)
 * @param {string|Date} value - 日期值
 * @returns {string} 格式化后的日期字符串 (YYYY-MM-DD HH:mm:ss)
 */
export function formatDateTime(value) {
  if (!value) return "";
  if (typeof value === "string") {
    return value.replace("T", " ").slice(0, 19);
  }
  if (value instanceof Date) {
    return value.toISOString().replace("T", " ").slice(0, 19);
  }
  return "";
}

/**
 * 转换为日期字符串(仅日期)
 * @param {string|Date} value - 日期值
 * @returns {string} 格式化后的日期字符串 (YYYY-MM-DD)
 */
export function toDateOnly(value) {
  if (!value) return "";
  if (value instanceof Date) {
    const copy = new Date(value);
    copy.setHours(0, 0, 0, 0);
    return copy.toISOString().slice(0, 10);
  }
  if (typeof value === "string" && value.length >= 10) {
    return value.slice(0, 10);
  }
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) {
    return "";
  }
  parsed.setHours(0, 0, 0, 0);
  return parsed.toISOString().slice(0, 10);
}

/**
 * 格式化百分比
 * @param {number} value - 数值 (0-100)
 * @returns {string} 格式化后的百分比字符串
 */
export function formatRate(value) {
  const numeric = Number(value);
  if (!Number.isFinite(numeric)) {
    return "--";
  }
  const bounded = Math.max(0, Math.min(100, numeric));
  return `${Math.round(bounded * 10) / 10}%`;
}

/**
 * 安全解析 JSON
 * @param {string} text - JSON 字符串
 * @returns {object|null} 解析后的对象或 null
 */
export function safeParseJson(text) {
  if (!text || typeof text !== "string") {
    return null;
  }
  try {
    return JSON.parse(text);
  } catch (error) {
    console.warn("[Helper] failed to parse JSON", text, error);
    return null;
  }
}

/**
 * 响应式窗口尺寸检测
 */
export function useResponsive() {
  const viewport = {
    width: typeof window !== "undefined" ? window.innerWidth : 1440,
  };

  const updateViewport = () => {
    if (typeof window === "undefined") return;
    viewport.width = window.innerWidth;
  };

  const isDesktop = () => viewport.width >= 1024;
  const isTablet = () => viewport.width >= 768 && viewport.width < 1024;
  const isMobile = () => viewport.width < 768;

  const drawerSize = (variant = "medium") => {
    if (!isMobile()) {
      if (variant === "large") return "40%";
      if (variant === "small") return "30%";
      return "36%";
    }
    return "100%";
  };

  const dialogWidth = (variant = "medium") => {
    if (isDesktop()) {
      if (variant === "large") return "640px";
      if (variant === "small") return "420px";
      return "520px";
    }
    if (isTablet()) {
      if (variant === "large") return "560px";
      if (variant === "small") return "360px";
      return "480px";
    }
    return "92%";
  };

  return {
    viewport,
    updateViewport,
    isDesktop,
    isTablet,
    isMobile,
    drawerSize,
    dialogWidth,
  };
}
