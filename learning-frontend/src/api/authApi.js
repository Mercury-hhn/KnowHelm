// Centralized auth client to avoid circular imports with http/store.
import axios from "axios";
import { getCsrfToken } from "../utils/csrf";
import { translate } from "../i18n";

const API_BASE = import.meta.env.VITE_API_BASE || "/api";

const authClient = axios.create({
  baseURL: API_BASE,
  withCredentials: false,
});

export const sendOtp = (payload, config) =>
  authClient.post("/auth/otp/send", payload, config);

export const loginWithOtp = (payload) =>
  authClient.post("/auth/otp/login", payload);

export const loginWithPassword = (payload) =>
  authClient.post("/auth/password/login", payload);

export const logout = (accessToken, refreshToken) => {
  const headers = {};
  if (accessToken) {
    headers.Authorization = `Bearer ${accessToken}`;
  }
  const body = { refreshToken: refreshToken || undefined };
  const config = Object.keys(headers).length ? { headers } : undefined;
  return authClient.post("/auth/logout", body, config);
};

export const refreshToken = async (refreshTokenValue) => {
  const response = await authClient.post("/auth/token/refresh", {
    refreshToken: refreshTokenValue,
  });
  const payload = response?.data;
  if (!payload || payload.code !== 0 || !payload.data?.accessToken) {
    const error = new Error(
      payload?.msg || translate("common.errors.requestFailed"),
    );
    error.response = {
      ...response,
      status: payload?.code === 401 ? 401 : response?.status || 401,
    };
    throw error;
  }
  return response;
};

// Keep this client independent of the auth store/http interceptors. The caller
// captures its account and token and discards a response after an account change.
export const uploadProfileAvatar = async (
  file,
  expectedAvatar,
  accessToken,
  config = {},
) => {
  const form = new FormData();
  form.append("file", file);
  form.append("expectedAvatar", expectedAvatar || "");
  const csrf = getCsrfToken();
  const response = await authClient.post("/auth/profile/avatar", form, {
    ...config,
    headers: {
      ...(csrf ? { "X-CSRF-TOKEN": csrf } : {}),
      ...config.headers,
      Authorization: `Bearer ${accessToken}`,
    },
  });
  if (response.data?.code !== 0) {
    const error = new Error(
      response.data?.msg || translate("common.errors.requestFailed"),
    );
    error.response = response;
    throw error;
  }
  return response;
};

// Public credential failures belong to the form, not the authenticated 401 lifecycle.
export const requestAuth = async (path, payload, config = {}) => {
  const csrfToken = getCsrfToken();
  const response = await authClient.post(
    path.replace(/^\/api\//, "/"),
    payload,
    {
      ...config,
      headers: {
        ...(csrfToken ? { "X-CSRF-TOKEN": csrfToken } : {}),
        ...config.headers,
      },
    },
  );
  const body = response.data;
  if (
    body &&
    Object.prototype.hasOwnProperty.call(body, "code") &&
    body.code !== 0
  ) {
    const error = new Error(
      body.msg || body.message || translate("common.errors.requestFailed"),
    );
    error.response = response;
    throw error;
  }
  return response;
};
