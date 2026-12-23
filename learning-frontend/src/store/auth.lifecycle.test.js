import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createPinia, setActivePinia } from "pinia";
import { useAuthStore } from "./auth";
import { SENSITIVE_CACHE_NAMES } from "../utils/accountCache";
import { logout, refreshToken } from "../api/authApi";
import http from "../api/http";

vi.mock("../api/authApi", () => ({ logout: vi.fn(), refreshToken: vi.fn() }));
vi.mock("../api/http", () => ({ default: { get: vi.fn() } }));

const deferred = () => {
  let resolve;
  const promise = new Promise((done) => {
    resolve = done;
  });
  return { promise, resolve };
};

describe("actual account logout lifecycle", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    localStorage.clear();
    sessionStorage.clear();
    setActivePinia(createPinia());
    logout.mockResolvedValue({});
    vi.stubGlobal("caches", { delete: vi.fn().mockResolvedValue(true) });
    vi.spyOn(console, "info").mockImplementation(() => {});
    vi.spyOn(console, "warn").mockImplementation(() => {});
    vi.spyOn(console, "error").mockImplementation(() => {});
  });
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  const signedIn = () => {
    const store = useAuthStore();
    store.applySession({
      accessToken: "account-a",
      refreshToken: "refresh-a",
      profile: { id: 1, role: "STUDENT" },
    });
    return store;
  };

  it("clears local identity and only sensitive caches even if server logout is unavailable", async () => {
    const store = signedIn();
    logout.mockRejectedValue(new Error("offline"));
    const pending = store.logout();
    expect(store.token).toBe("");
    expect(store.profile).toBeNull();
    await pending;
    expect(logout).toHaveBeenCalledWith("account-a", "refresh-a");
    expect(globalThis.caches.delete.mock.calls.map(([name]) => name)).toEqual(
      SENSITIVE_CACHE_NAMES,
    );
    expect(sessionStorage.getItem("learning_token")).toBeNull();
    expect(sessionStorage.getItem("learning_refresh_token")).toBeNull();
    expect(sessionStorage.getItem("learning_profile")).toBeNull();
  });

  it("never restores an account when its refresh completes after logout", async () => {
    const store = signedIn();
    const old = deferred();
    refreshToken.mockReturnValue(old.promise);
    const refreshing = store.refreshSession();
    await store.logout();
    old.resolve({
      data: {
        data: {
          accessToken: "late-a",
          refreshToken: "late-refresh",
          profile: { id: 1 },
        },
      },
    });
    await refreshing;
    expect(store.token).toBe("");
    expect(store.profile).toBeNull();
  });

  it("does not replace the new account profile with a late previous-account response", async () => {
    const store = signedIn();
    const old = deferred();
    http.get.mockReturnValue(old.promise);
    const fetching = store.fetchProfile();
    await store.logout();
    store.applySession({
      accessToken: "account-b",
      profile: { id: 2, role: "TEACHER" },
    });
    old.resolve({ data: { data: { id: 1, role: "STUDENT" } } });
    await fetching;
    expect(store.profile.id).toBe(2);
    expect(store.token).toBe("account-b");
  });

  it("attempts all cache removals and keeps identity cleared if a cache deletion fails", async () => {
    const store = signedIn();
    globalThis.caches.delete.mockRejectedValueOnce(
      new Error("cache unavailable"),
    );
    await store.logout();
    expect(globalThis.caches.delete).toHaveBeenCalledTimes(
      SENSITIVE_CACHE_NAMES.length,
    );
    expect(store.token).toBe("");
    expect(store.profile).toBeNull();
    expect(console.warn).toHaveBeenCalledWith(
      "[AUTH] Account cache cleanup incomplete",
    );
  });
  it("keeps account lifecycle stable across refresh and role response but detects same-token relogin", async () => {
    const store = signedIn();
    const account = store.accountRevision;
    refreshToken.mockResolvedValue({
      data: {
        data: {
          accessToken: "rotated",
          refreshToken: "refresh-rotated",
          role: "STUDENT",
        },
      },
    });
    await store.refreshSession();
    expect(store.accountRevision).toBe(account);
    store.applySession(
      { accessToken: "role-token", role: "TEACHER" },
      { preserveAccount: true },
    );
    expect(store.accountRevision).toBe(account);
    await store.logout();
    store.applySession({ accessToken: "account-a", role: "STUDENT" });
    expect(store.accountRevision).toBeGreaterThan(account);
  });
});
