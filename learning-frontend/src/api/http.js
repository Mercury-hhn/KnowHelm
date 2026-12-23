import axios from "axios";
import { translate as t } from "../i18n";
import { useAuthStore } from "../store/auth";
import notify from "../utils/notify";
import { getCsrfToken } from "../utils/csrf";

// 在开发环境默认走 Vite 代理（/api），生产可通过 VITE_API_BASE 覆盖。
export const API_BASE = import.meta.env.VITE_API_BASE || "/api";

const instance = axios.create({
  baseURL: API_BASE,
});

const isApiPayload = (payload) =>
  payload &&
  typeof payload === "object" &&
  Object.prototype.hasOwnProperty.call(payload, "code");

let isRefreshing = false;
const requestQueue = [];

instance.interceptors.request.use(async (config) => {
  // 兼容旧代码里手动写了 /api/ 前缀的情况，避免变成 /api/api/xxx
  if (config.url && config.url.startsWith("/api/")) {
    config.url = config.url.replace(/^\/api\//, "/");
  }
  const auth = useAuthStore();
  if (auth?.token) {
    const now = Date.now();
    const expiresAt = auth.expiresAt || 0;
    const refreshToken = auth.refreshToken;
    const willExpireSoon = expiresAt && expiresAt - now <= 60_000;

    if (willExpireSoon && refreshToken) {
      try {
        await auth.refreshSession();
      } catch (error) {
        console.warn("[HTTP] Failed to refresh session before request", error);
        if (!auth.token) {
          return Promise.reject(error);
        }
      }
    }

    const latestToken = auth.token;
    if (latestToken) {
      config.headers = config.headers || {};
      config.headers.Authorization = `Bearer ${latestToken}`;
    }
  }

  // Add CSRF protection for state-changing requests
  // 修复 FE-SECURITY-04: 缺少CSRF保护
  const method = config.method?.toLowerCase();
  if (["post", "put", "patch", "delete"].includes(method)) {
    const csrfToken = getCsrfToken();
    if (csrfToken) {
      config.headers = config.headers || {};
      config.headers["X-CSRF-TOKEN"] = csrfToken;
    }
  }

  return config;
});

const redirectToLogin = () => {
  if (window.location.pathname === "/login") {
    return;
  }
  const current = `${window.location.pathname || "/"}${window.location.search || ""}`;
  window.location.href =
    current && current !== "/"
      ? `/login?returnTo=${encodeURIComponent(current)}`
      : "/login";
};

const handleUnauthorizedResponse = async (auth, originalRequest, error) => {
  if (auth?.refreshToken && !originalRequest?._retry) {
    if (isRefreshing) {
      return new Promise((resolve, reject) => {
        requestQueue.push((tokenError) => {
          if (tokenError) {
            reject(tokenError);
            return;
          }
          originalRequest._retry = true;
          resolve(instance(originalRequest));
        });
      });
    }

    isRefreshing = true;
    console.info("[HTTP][401] Access token expired, attempting refresh");
    try {
      await auth.refreshSession();
      if (!auth.token) {
        throw new Error("Session refresh did not restore an access token");
      }
      requestQueue.splice(0).forEach((cb) => cb());
      originalRequest._retry = true;
      return instance(originalRequest);
    } catch (refreshError) {
      console.error("[HTTP][401] Refresh token flow failed", refreshError);
      requestQueue.splice(0).forEach((cb) => cb(refreshError));
      if (originalRequest?.signal?.aborted) {
        return Promise.reject(refreshError);
      }
      await auth.logout();
      redirectToLogin();
      return Promise.reject(refreshError);
    } finally {
      isRefreshing = false;
    }
  }

  console.warn("[HTTP][401] Unauthorized response, forcing logout");
  await auth.logout();
  redirectToLogin();
  return Promise.reject(error);
};

instance.interceptors.response.use(
  (response) => {
    const payload = response?.data;
    if (isApiPayload(payload) && payload.code !== 0) {
      const bizError = new Error(
        payload?.msg || t("common.errors.requestFailed"),
      );
      bizError.response = {
        ...response,
        data: payload,
        status: payload.code || response.status,
      };
      if (payload.code === 401) {
        const auth = useAuthStore();
        return handleUnauthorizedResponse(auth, response.config, bizError);
      }
      if (response.config?.showBizError && payload?.msg) {
        notify.error(payload.msg);
      }
      return Promise.reject(bizError);
    }
    return response;
  },
  async (error) => {
    // Requests cancelled by a route/account change must not log out the new
    // account or display an error toast in its workspace.
    if (axios.isCancel(error) || error.config?.signal?.aborted) {
      return Promise.reject(error);
    }
    const auth = useAuthStore();
    const status = error.response?.status;
    const originalRequest = error.config;
    const silentHttpError = Boolean(originalRequest?.silentHttpError);

    if (status === 401) {
      return handleUnauthorizedResponse(auth, originalRequest, error);
    } else if (silentHttpError) {
      // Still log for debugging
      console.warn("[HTTP] Silent error:", status, error.message);
      return Promise.reject(error);
    } else if (status >= 500) {
      console.error("[HTTP][5xx] Server error", error);
      notify.error(t("common.errors.serverBusy"));
    } else if (status >= 400) {
      console.error("[HTTP][4xx] Client error", error);
      const message =
        error.response?.data?.msg || t("common.errors.requestFailed");
      notify.error(message);
    } else if (error.code === "ECONNABORTED" || error.code === "ERR_NETWORK") {
      console.error("[HTTP] Network error", error);
      if (!navigator.onLine) {
        notify.error(t("common.errors.networkOffline") || "网络连接已断开");
      } else {
        notify.error(t("common.errors.networkError") || "网络请求失败");
      }
    } else {
      console.error("[HTTP] Request failed", error);
      notify.error(t("common.errors.requestFailed") || "请求失败");
    }

    return Promise.reject(error);
  },
);

export default instance;
