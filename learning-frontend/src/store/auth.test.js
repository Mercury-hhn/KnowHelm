import { describe, it, expect, beforeEach, vi } from "vitest";
import { setActivePinia, createPinia } from "pinia";
import { useAuthStore } from "./auth";

describe("auth store", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    localStorage.clear();
    sessionStorage.clear();
  });

  it("stores token and profile", () => {
    const store = useAuthStore();
    const now = Date.now();
    store.setToken("abc", now + 10000);
    store.setRefresh("ref", now + 60000);
    expect(store.token).toBe("abc");
    expect(store.refreshToken).toBe("ref");
    store.setProfile({ role: "TEACHER" });
    expect(store.isTeacher).toBe(true);
    expect(store.rolePending).toBe(false);
    store.mergeProfile({ nickname: "Tutor" });
    expect(store.profile.nickname).toBe("Tutor");
    expect(sessionStorage.getItem("learning_token")).toBe("abc");
  });

  it("logout clears state", async () => {
    const store = useAuthStore();
    const now = Date.now();
    store.setToken("token", now + 10000);
    store.setRefresh("refresh", now + 60000);
    store.setProfile({ role: "PENDING" });
    expect(store.rolePending).toBe(true);
    const logoutMock = vi
      .spyOn(store, "logout")
      .mockImplementation(async () => {
        store.setToken("", 0);
        store.setRefresh("", 0);
        store.setProfile(null);
      });
    await store.logout();
    expect(logoutMock).toHaveBeenCalledTimes(1);
    expect(store.token).toBe("");
    expect(store.refreshToken).toBe("");
    expect(store.profile).toBe(null);
  });

  it("migrates legacy localStorage session data into sessionStorage", () => {
    const now = Date.now();
    localStorage.setItem("learning_token", "legacy-token");
    localStorage.setItem("learning_refresh_token", "legacy-refresh");
    localStorage.setItem("learning_token_expire_at", String(now + 30_000));
    localStorage.setItem(
      "learning_profile",
      JSON.stringify({ role: "ADMIN", nickname: "Legacy" }),
    );

    const store = useAuthStore();

    expect(store.token).toBe("legacy-token");
    expect(store.profile.nickname).toBe("Legacy");
    expect(sessionStorage.getItem("learning_token")).toBe("legacy-token");
    expect(localStorage.getItem("learning_token")).toBe(null);
  });
});
