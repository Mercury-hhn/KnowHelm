import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick } from "vue";
import { createPinia, setActivePinia } from "pinia";
import Onboarding from "./Onboarding.vue";
import { useAuthStore } from "../store/auth";
import http from "../api/http";
import { refreshToken } from "../api/authApi";
const push = vi.hoisted(() => vi.fn());
vi.mock("vue-router", () => ({
  useRouter: () => ({ push }),
  onBeforeRouteLeave: vi.fn(),
}));
vi.mock("vue-i18n", () => ({
  useI18n: () => ({ t: (key) => key, tm: () => [] }),
}));
vi.mock("../i18n", () => ({ translate: (key) => key }));
vi.mock("../utils/notify", () => ({
  default: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
}));
vi.mock("../api/authApi", () => ({ refreshToken: vi.fn(), logout: vi.fn() }));
let app, host, originalAdapter;
beforeEach(() => {
  vi.clearAllMocks();
  localStorage.clear();
  sessionStorage.clear();
  setActivePinia(createPinia());
  originalAdapter = http.defaults.adapter;
  window.matchMedia = vi.fn(() => ({
    matches: false,
    addListener() {},
    removeListener() {},
  }));
  vi.spyOn(console, "info").mockImplementation(() => {});
});
afterEach(() => {
  app?.unmount();
  host?.remove();
  http.defaults.adapter = originalAdapter;
  vi.restoreAllMocks();
});
const flush = async () => {
  await new Promise((resolve) => setTimeout(resolve, 100));
  await nextTick();
};
describe("onboarding with actual HTTP refresh interception", () => {
  it.each(["preflight", "401 retry"])(
    "finishes role submission after %s token rotation",
    async (mode) => {
      const auth = useAuthStore();
      auth.applySession({
        accessToken: "pending",
        refreshToken: "refresh",
        expiresAt: Date.now() + (mode === "preflight" ? 30000 : 3600000),
        profile: { id: 1, role: "PENDING" },
      });
      const account = auth.accountRevision;
      refreshToken.mockResolvedValue({
        data: {
          data: {
            accessToken: "rotated",
            refreshToken: "refresh-2",
            expiresAt: Date.now() + 3600000,
            role: "PENDING",
          },
        },
      });
      let roleCalls = 0;
      http.defaults.adapter = async (config) => {
        if (config.url === "/auth/role") {
          roleCalls++;
          if (mode === "401 retry" && roleCalls === 1)
            throw {
              config,
              response: { status: 401, data: { msg: "expired" } },
            };
          return {
            config,
            status: 200,
            data: {
              code: 0,
              data: {
                accessToken: "selected",
                refreshToken: "refresh-3",
                expiresAt: Date.now() + 3600000,
                role: "TEACHER",
              },
            },
          };
        }
        return {
          config,
          status: 200,
          data: { code: 0, data: { id: 1, role: "TEACHER" } },
        };
      };
      host = document.createElement("div");
      document.body.append(host);
      app = createApp(Onboarding);
      app.mount(host);
      host.querySelector(".role-card").click();
      await flush();
      host.querySelector(".selection-submit").click();
      await flush();
      expect(refreshToken).toHaveBeenCalledOnce();
      expect(roleCalls).toBe(mode === "preflight" ? 1 : 2);
      expect(auth.accountRevision).toBe(account);
      expect(auth.profile.role).toBe("TEACHER");
      expect(push).toHaveBeenCalledWith("/teach/overview");
    },
  );
});
