import { defineStore } from "pinia";
import { computed, ref } from "vue";
import http from "../api/http";
import { clearSensitiveCaches } from "../utils/accountCache";
import {
  logout as requestLogout,
  refreshToken as requestRefreshToken,
} from "../api/authApi";

const TOKEN_KEY = "learning_token";
const REFRESH_TOKEN_KEY = "learning_refresh_token";
const EXPIRES_AT_KEY = "learning_token_expire_at";
const REFRESH_EXPIRES_AT_KEY = "learning_refresh_expire_at";
const PROFILE_KEY = "learning_profile";

const resolveStorage = (type) => {
  if (typeof window === "undefined") {
    return null;
  }
  try {
    const storage = window[type];
    const probeKey = "__learning_storage_probe__";
    storage.setItem(probeKey, "1");
    storage.removeItem(probeKey);
    return storage;
  } catch (error) {
    return null;
  }
};

const sessionStore = resolveStorage("sessionStorage");
const localStore = resolveStorage("localStorage");
const primaryStore = sessionStore || localStore;
const legacyStore = primaryStore === sessionStore ? localStore : null;

const readStoredValue = (key) => {
  const current = primaryStore?.getItem(key);
  if (current !== null && current !== undefined) {
    return current;
  }
  const legacy = legacyStore?.getItem(key);
  if (legacy !== null && legacy !== undefined) {
    primaryStore?.setItem(key, legacy);
    legacyStore?.removeItem(key);
    return legacy;
  }
  return null;
};

const writeStoredValue = (key, value) => {
  if (!primaryStore) {
    return;
  }
  primaryStore.setItem(key, value);
  legacyStore?.removeItem(key);
};

const removeStoredValue = (key) => {
  primaryStore?.removeItem(key);
  legacyStore?.removeItem(key);
};

const parseStoredProfile = () => {
  const raw = readStoredValue(PROFILE_KEY);
  if (!raw) {
    return null;
  }
  try {
    return JSON.parse(raw);
  } catch (error) {
    removeStoredValue(PROFILE_KEY);
    return null;
  }
};

export const useAuthStore = defineStore("auth", () => {
  const token = ref(readStoredValue(TOKEN_KEY) || "");
  const refreshToken = ref(readStoredValue(REFRESH_TOKEN_KEY) || "");
  const expiresAt = ref(Number(readStoredValue(EXPIRES_AT_KEY) || 0));
  const refreshExpiresAt = ref(
    Number(readStoredValue(REFRESH_EXPIRES_AT_KEY) || 0),
  );
  const profile = ref(parseStoredProfile());
  let refreshPromise = null;
  let sessionRevision = 0;
  // Account lifecycle stays stable through token rotation, but changes on login/logout.
  const accountRevision = ref(0);

  const isAuthenticated = computed(() => {
    if (!token.value) return false;
    if (!expiresAt.value) return true;
    return Date.now() < expiresAt.value;
  });
  const canRefresh = computed(() => {
    if (!refreshToken.value) return false;
    if (refreshExpiresAt.value && Date.now() >= refreshExpiresAt.value)
      return false;
    return true;
  });
  const isStudent = computed(() => profile.value?.role === "STUDENT");
  const isTeacher = computed(() => profile.value?.role === "TEACHER");
  const isAdmin = computed(() => profile.value?.role === "ADMIN");
  const rolePending = computed(() => profile.value?.role === "PENDING");

  const setToken = (value, expire = 0) => {
    token.value = value || "";
    if (token.value) {
      writeStoredValue(TOKEN_KEY, token.value);
      expiresAt.value = expire;
      if (expire) {
        writeStoredValue(EXPIRES_AT_KEY, String(expire));
      } else {
        removeStoredValue(EXPIRES_AT_KEY);
      }
    } else {
      removeStoredValue(TOKEN_KEY);
      removeStoredValue(EXPIRES_AT_KEY);
      expiresAt.value = 0;
    }
  };

  const setRefresh = (value, expire = 0) => {
    refreshToken.value = value || "";
    if (refreshToken.value) {
      writeStoredValue(REFRESH_TOKEN_KEY, refreshToken.value);
      refreshExpiresAt.value = expire;
      if (expire) {
        writeStoredValue(REFRESH_EXPIRES_AT_KEY, String(expire));
      } else {
        removeStoredValue(REFRESH_EXPIRES_AT_KEY);
      }
    } else {
      removeStoredValue(REFRESH_TOKEN_KEY);
      removeStoredValue(REFRESH_EXPIRES_AT_KEY);
      refreshExpiresAt.value = 0;
    }
  };

  const setProfile = (value) => {
    profile.value = value;
    if (value) {
      writeStoredValue(PROFILE_KEY, JSON.stringify(value));
    } else {
      removeStoredValue(PROFILE_KEY);
    }
  };

  const mergeProfile = (partial) => {
    const next = { ...(profile.value || {}), ...(partial || {}) };
    setProfile(next);
  };

  const applySession = (payload, { preserveAccount = false } = {}) => {
    if (!payload) return;
    if (!preserveAccount) accountRevision.value++;
    sessionRevision++;
    setToken(payload.accessToken, payload.expiresAt || 0);
    setRefresh(payload.refreshToken, payload.refreshExpiresAt || 0);
    if (payload.profile) {
      setProfile(payload.profile);
    } else if (payload.role) {
      // Login response contains role directly, not nested in profile
      mergeProfile({ role: payload.role });
    }
  };

  const logout = async () => {
    const accessToken = token.value;
    const previousRefreshToken = refreshToken.value;
    // End the local session immediately, even if server revocation is offline.
    if (typeof window !== "undefined")
      window.dispatchEvent(new window.CustomEvent("learning-auth-logout"));
    sessionRevision++;
    refreshPromise = null;
    setToken("");
    setRefresh("");
    setProfile(null);
    // Clear credentials before advancing the account epoch. This prevents
    // synchronous lifecycle watchers from briefly starting a new transport
    // with the old identity while logout is clearing the session.
    accountRevision.value++;

    // 通知Service Worker清理账户数据
    if ("serviceWorker" in navigator && navigator.serviceWorker.controller) {
      navigator.serviceWorker.controller.postMessage({
        type: "CLEAR_ACCOUNT_DATA",
        timestamp: Date.now(),
      });
    }
    const cleanup = clearSensitiveCaches().catch(() => {
      console.warn("[AUTH] Account cache cleanup incomplete");
    });
    try {
      if (accessToken || previousRefreshToken) {
        await requestLogout(accessToken, previousRefreshToken);
        console.info("[AUTH] Logout request sent");
      }
    } catch (err) {
      console.error("[AUTH] Logout request failed", err);
    } finally {
      await cleanup;
    }
  };

  const fetchProfile = async () => {
    if (!token.value) return;
    const revision = sessionRevision;
    const { data } = await http.get("/auth/profile");
    if (revision === sessionRevision && token.value) setProfile(data.data);
  };

  const refreshSession = async () => {
    if (!refreshToken.value) {
      throw new Error("Missing refresh token");
    }
    if (refreshExpiresAt.value && Date.now() >= refreshExpiresAt.value) {
      await logout();
      throw new Error("Refresh token expired");
    }
    if (refreshPromise) {
      return refreshPromise;
    }
    const revision = sessionRevision;
    const pendingRefresh = requestRefreshToken(refreshToken.value)
      .then(({ data }) => {
        if (revision !== sessionRevision) return;
        const hasBizCode =
          data && Object.prototype.hasOwnProperty.call(data, "code");
        if (
          !data ||
          (hasBizCode && data.code !== 0) ||
          !data.data?.accessToken
        ) {
          throw new Error(data?.msg || "Refresh token rejected");
        }
        console.info("[AUTH] Refresh token success");
        applySession(data.data, { preserveAccount: true });
        return data.data;
      })
      .catch(async (error) => {
        if (revision !== sessionRevision) return;
        console.error("[AUTH] Refresh token failed", error);
        await logout();
        throw error;
      })
      .finally(() => {
        if (refreshPromise === pendingRefresh) refreshPromise = null;
      });
    refreshPromise = pendingRefresh;
    return refreshPromise;
  };

  const hasAnyRole = (roles) => {
    if (!roles) return false;
    const current = profile.value?.role;
    if (!current) return false;
    const list = Array.isArray(roles) ? roles : [roles];
    return list.includes(current);
  };

  // Alias for single role check (used in AppLayout.vue)
  const hasRole = (role) => {
    return profile.value?.role === role;
  };

  return {
    token,
    accountRevision,
    refreshToken,
    expiresAt,
    refreshExpiresAt,
    profile,
    isAuthenticated,
    canRefresh,
    isStudent,
    isTeacher,
    isAdmin,
    rolePending,
    setToken,
    setRefresh,
    setProfile,
    mergeProfile,
    applySession,
    fetchProfile,
    refreshSession,
    hasAnyRole,
    hasRole,
    logout,
  };
});
