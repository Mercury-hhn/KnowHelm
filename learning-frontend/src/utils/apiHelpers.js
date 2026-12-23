import { translate as t } from "../i18n";

/**
 * API 响应解析工具
 *
 * 统一处理 API 响应格式、错误信息提取和业务逻辑判断
 */

/**
 * 检查是否为标准 API 响应格式
 * @param {*} payload - 响应数据
 * @returns {boolean}
 */
export function isApiPayload(payload) {
  return (
    payload &&
    typeof payload === "object" &&
    Object.prototype.hasOwnProperty.call(payload, "code")
  );
}

/**
 * 解析 API 响应
 * @param {Object} response - Axios 响应对象
 * @param {number} defaultStatus - 默认状态码
 * @returns {Object} 解析后的响应数据
 * @throws {Error} 当响应格式不符合预期时
 */
export function parseApiResponse(response, defaultStatus = 400) {
  if (!response || typeof response !== "object") {
    throw new Error("Invalid response object");
  }

  const payload = response.data;

  // 检查是否为标准 API 格式
  if (!isApiPayload(payload)) {
    return {
      code: response.status || defaultStatus,
      msg: response.statusText || "Unknown error",
      data: payload,
    };
  }

  return {
    code: payload.code ?? defaultStatus,
    msg: payload.msg || payload.message || "",
    data: payload.data,
  };
}

/**
 * 标准化错误消息
 * @param {Error|Object} error - 错误对象
 * @param {string} fallbackMsg - 备用错误消息
 * @returns {string} 标准化的错误消息
 */
export function normalizeErrorMessage(
  error,
  fallbackMsg = t("common.errors.operationFailed"),
) {
  if (!error) return fallbackMsg;

  // Axios 错误
  if (error.response?.data?.msg) {
    return error.response.data.msg;
  }

  // 业务错误
  if (error.message) {
    return error.message;
  }

  // 网络错误
  if (error.code === "ECONNABORTED") {
    return t("common.errors.timeout");
  }

  if (error.code === "ERR_NETWORK") {
    return t("common.errors.networkError");
  }

  return fallbackMsg;
}

/**
 * 判断是否为业务错误（非系统级错误）
 * @param {Error} error - 错误对象
 * @returns {boolean}
 */
export function isBusinessError(error) {
  const status = error.response?.status;
  // 4xx 通常是业务错误，5xx 是系统错误
  return status >= 400 && status < 500;
}

/**
 * 判断是否为认证错误
 * @param {Error} error - 错误对象
 * @returns {boolean}
 */
export function isAuthError(error) {
  const status = error.response?.status;
  return status === 401 || status === 403;
}

/**
 * 判断是否为服务器错误
 * @param {Error} error - 错误对象
 * @returns {boolean}
 */
export function isServerError(error) {
  const status = error.response?.status;
  return status >= 500;
}

/**
 * 请求重试工具
 * @param {Function} requestFn - 请求函数
 * @param {Object} options - 重试选项
 * @param {number} options.maxRetries - 最大重试次数
 * @param {number} options.retryDelay - 重试延迟（毫秒）
 * @param {Function} options.shouldRetry - 判断是否应该重试的函数
 * @returns {Promise} 请求结果
 */
export async function retryRequest(requestFn, options = {}) {
  const {
    maxRetries = 3,
    retryDelay = 1000,
    shouldRetry = isServerError,
  } = options;

  let lastError;

  for (let attempt = 0; attempt <= maxRetries; attempt++) {
    try {
      return await requestFn();
    } catch (error) {
      lastError = error;

      // 如果不应该重试，或已达最大重试次数，直接抛出错误
      if (!shouldRetry(error) || attempt === maxRetries) {
        throw error;
      }

      // 等待后重试
      console.warn(
        `[API] Request failed, retrying (${attempt + 1}/${maxRetries})...`,
        error,
      );
      await new Promise((resolve) =>
        setTimeout(resolve, retryDelay * (attempt + 1)),
      );
    }
  }

  throw lastError;
}

/**
 * 提取分页信息
 * @param {Object} data - API 响应数据
 * @returns {Object} 分页信息
 */
export function extractPaginationInfo(data) {
  if (!data) {
    return { page: 1, size: 10, total: 0, records: [] };
  }

  const records = Array.isArray(data.records)
    ? data.records
    : Array.isArray(data.list)
      ? data.list
      : Array.isArray(data.data)
        ? data.data
        : [];
  const reportedTotal = Number(data.total);

  // 支持多种分页格式
  return {
    page: data.current || data.page || 1,
    size: data.size || data.pageSize || 10,
    total:
      Number.isFinite(reportedTotal) && reportedTotal >= records.length
        ? reportedTotal
        : records.length,
    records,
  };
}

/**
 * 安全解析 JSON（从 useTeachHelpers 移过来）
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
    console.warn("[API] Failed to parse JSON", text, error);
    return null;
  }
}
