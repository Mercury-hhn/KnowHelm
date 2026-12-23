/* eslint-disable vue/one-component-per-file -- shared test harness fixtures */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, defineComponent, h, nextTick, reactive } from "vue";
import { createMemoryHistory, createRouter } from "vue-router";
import { createI18n } from "vue-i18n";
import zhCN from "@/locales/zh-CN.json";
import http from "@/api/http";
import notify from "@/utils/notify";
import AppLayout from "@/components/AppLayout.vue";
import AvatarEditor from "@/components/profile/AvatarEditor.vue";
import { uploadProfileAvatar } from "@/api/authApi";
import appRouter from "@/router";
import {
  activeNavigationPath,
  adminSections,
  canNavigate,
  commonBlueprint,
  teacherSections,
} from "./shellNavigation";

vi.mock("@/hooks/useWebSocket", () => ({ useWebSocket: () => ({}) }));
let auth;
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth }));
vi.mock("@/components/common/GlobalSearch.vue", () => ({
  default: defineComponent({
    setup: () => () => h("button", { class: "search-test" }, "Search"),
  }),
}));
vi.mock("@/api/http", () => ({ default: { put: vi.fn(), get: vi.fn() } }));
vi.mock("@/api/authApi", () => ({ uploadProfileAvatar: vi.fn() }));
vi.mock("@/utils/protectedAsset", () => ({
  loadAuthenticatedBlob: vi.fn(async () => ({ data: new Blob(["png"]) })),
}));
vi.mock("@/utils/notify", () => ({ default: { success: vi.fn() } }));

let app;
let host;
let router;
const bodyOverflow = () => document.body.style.overflow;
const flush = async () => {
  await nextTick();
  await new Promise((resolve) => setTimeout(resolve, 40));
  await nextTick();
};
const leaf = defineComponent({
  setup: () => () => h("div", { class: "route-body" }, "Business content"),
});
const outlet = defineComponent({ template: "<router-view />" });
const mapRoutes = (routes, page = leaf) =>
  routes.map((route) => ({
    ...route,
    component: route.children ? outlet : page,
    children: route.children ? mapRoutes(route.children, page) : undefined,
  }));
const mount = async (
  role = "STUDENT",
  path = "/courses",
  width = 1440,
  page = leaf,
) => {
  Object.defineProperty(window, "innerWidth", {
    configurable: true,
    value: width,
  });
  auth = reactive({
    token: "test-token",
    accountRevision: 0,
    profile: { id: 1, role, nickname: "First User" },
    isAuthenticated: true,
    get rolePending() {
      return this.profile.role === "PENDING";
    },
    get isStudent() {
      return this.profile.role === "STUDENT";
    },
    get isTeacher() {
      return this.profile.role === "TEACHER";
    },
    get isAdmin() {
      return this.profile.role === "ADMIN";
    },
    hasAnyRole(roles) {
      return roles.includes(this.profile.role);
    },
    logout: vi.fn(async () => {
      auth.token = "";
      auth.isAuthenticated = false;
      auth.profile = {};
    }),
    mergeProfile: vi.fn((profile) => {
      auth.profile = { ...auth.profile, ...profile };
    }),
    fetchProfile: vi.fn(async () => {}),
  });
  router = createRouter({
    history: createMemoryHistory(),
    routes: mapRoutes(appRouter.options.routes, page),
  });
  await router.push(path);
  await router.isReady();
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(AppLayout);
  app.use(router);
  app.use(
    createI18n({ legacy: false, locale: "zh-CN", messages: { "zh-CN": zhCN } }),
  );
  app.mount(host);
  await flush();
};

beforeEach(() => {
  vi.stubGlobal(
    "matchMedia",
    vi.fn(() => ({
      matches: false,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    })),
  );
  vi.stubGlobal(
    "ResizeObserver",
    class {
      observe() {}
      unobserve() {}
      disconnect() {}
    },
  );
  localStorage.clear();
  vi.clearAllMocks();
  http.put.mockReset();
  http.get.mockReset();
  uploadProfileAvatar.mockReset();
  vi.stubGlobal(
    "URL",
    class extends URL {
      static createObjectURL() {
        return "blob:synthetic-avatar";
      }
      static revokeObjectURL() {}
    },
  );
});
afterEach(async () => {
  // Let real AntDV transition callbacks settle before tearing down jsdom.
  await new Promise((resolve) => setTimeout(resolve, 350));
  app?.unmount();
  app = undefined;
  await flush();
  document.body.innerHTML = "";
  document.body.style.overflow = "";
  vi.unstubAllGlobals();
});

describe("shared role shell with actual Element Plus components", () => {
  it.each([
    ["STUDENT", "/courses"],
    ["TEACHER", "/teach/overview"],
    ["ADMIN", "/admin/dashboard"],
  ])("renders one header and one body for %s", async (role, path) => {
    await mount(role, path);
    expect(document.querySelectorAll(".role-shell__header")).toHaveLength(1);
    expect(document.querySelectorAll(".role-shell__content")).toHaveLength(1);
    expect(document.querySelectorAll(".route-body")).toHaveLength(1);
    expect(document.querySelector(".role-shell__sidebar")).not.toBeNull();
    expect(document.querySelector(".el-breadcrumb")).not.toBeNull();
    expect(document.querySelector(".search-test")).not.toBeNull();
    for (const link of document.querySelectorAll(".role-shell nav a"))
      expect(link.getAttribute("href")).toMatch(/^\//);
  });

  it.each([
    "/login",
    "/forgot-password",
    "/missing",
    "/resources/video/12",
    "/quiz/12/attempt",
  ])("omits protected toolbar for %s", async (path) => {
    await mount("STUDENT", path);
    expect(document.querySelector(".role-shell")).toBeNull();
    expect(document.querySelector(".route-body")).not.toBeNull();
  });

  it("shows no protected actions for PENDING", async () => {
    await mount("PENDING", "/onboarding");
    expect(document.querySelector(".role-shell")).toBeNull();
    expect(canNavigate(router, auth, "/courses")).toBe(false);
  });

  it("uses actual route metadata to expose every permitted entry and reject other roles", async () => {
    await mount();
    expect(commonBlueprint.map(([path]) => path)).toEqual(
      expect.arrayContaining([
        "/courses",
        "/assignments",
        "/assistant",
        "/",
        "/peer-reviews",
        "/wrong-questions",
        "/calendar",
        "/achievements",
        "/notices",
        "/me",
      ]),
    );
    const teacherPaths = teacherSections((key) => key).flatMap(({ items }) =>
      items.map(({ path }) => path),
    );
    const adminPaths = adminSections((key) => key).flatMap(({ items }) =>
      items.map(({ path }) => path),
    );
    expect(teacherPaths).toHaveLength(12);
    expect(adminPaths).toHaveLength(18);
    expect(canNavigate(router, auth, "/teach/courses")).toBe(false);
    expect(canNavigate(router, auth, "/admin/courses")).toBe(false);
    auth.profile.role = "TEACHER";
    expect(teacherPaths.every((path) => canNavigate(router, auth, path))).toBe(
      true,
    );
    expect(canNavigate(router, auth, "/assignments")).toBe(false);
    expect(canNavigate(router, auth, "/podcasts")).toBe(true);
    auth.profile.role = "ADMIN";
    expect(adminPaths.every((path) => canNavigate(router, auth, path))).toBe(
      true,
    );
    expect(canNavigate(router, auth, "/podcasts")).toBe(false);
    expect(canNavigate(router, auth, "/messages")).toBe(true);
  });

  it("keeps details and query/history selection synchronized", async () => {
    await mount("TEACHER", "/teach/assignments/42?tab=review");
    expect(
      document.querySelector('[aria-current="page"]')?.getAttribute("href"),
    ).toBe("/teach/assignments");
    await router.push("/teach/courses/2/sections?tab=materials");
    await flush();
    expect(
      document.querySelector('[aria-current="page"]')?.getAttribute("href"),
    ).toBe("/teach/courses");
    router.back();
    await flush();
    expect(
      document.querySelector('[aria-current="page"]')?.getAttribute("href"),
    ).toBe("/teach/assignments");
    expect(activeNavigationPath([], "/course/7/discussion")).toBe("/courses");
  });

  it("opens the actual mobile Drawer, locks scroll, closes by Escape, restores trigger and unlocks", async () => {
    await mount("STUDENT", "/courses", 390);
    const trigger = document.querySelector(".role-shell__nav-trigger");
    trigger.focus();
    trigger.click();
    await flush();
    expect(trigger.getAttribute("aria-expanded")).toBe("true");
    expect(
      document.querySelector('.el-drawer [role="menu"]'),
    ).not.toBeNull();
    expect(bodyOverflow()).toBe("hidden");
    document.querySelector(".el-drawer").dispatchEvent(
      new window.KeyboardEvent("keydown", {
        key: "Escape",
        keyCode: 27,
        bubbles: true,
      }),
    );
    await new Promise((resolve) => setTimeout(resolve, 500));
    await flush();
    expect(trigger.getAttribute("aria-expanded")).toBe("false");
    expect(bodyOverflow()).toBe("");
    expect(document.activeElement).toBe(trigger);
  });

  it("closes mobile navigation after choosing a real href and releases scroll on unmount", async () => {
    await mount("STUDENT", "/courses", 390);
    document.querySelector(".role-shell__nav-trigger").click();
    await flush();
    document
      .querySelector('.el-drawer a[href="/assignments"]')
      .click();
    await flush();
    expect(router.currentRoute.value.path).toBe("/assignments");
    expect(
      document
        .querySelector(".role-shell__nav-trigger")
        .getAttribute("aria-expanded"),
    ).toBe("false");
    document.querySelector(".role-shell__nav-trigger").click();
    await flush();
    app.unmount();
    app = undefined;
    await flush();
    expect(bodyOverflow()).toBe("");
  });

  it("aborts a previous account nickname request and ignores its late success", async () => {
    await mount();
    let finish;
    http.put.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    );
    document.querySelector(".role-shell__account").click();
    await flush();
    [...document.querySelectorAll(".el-dropdown-menu__item")]
      .find((el) => el.textContent.includes("修改昵称"))
      .click();
    await flush();
    const input = document.querySelector("#shell-nickname");
    input.value = "Late nickname";
    input.dispatchEvent(new window.Event("input", { bubbles: true }));
    await flush();
    document.querySelector(".role-shell-nickname-save").click();
    await flush();
    const signal = http.put.mock.calls[0][2].signal;
    auth.profile = { id: 2, role: "STUDENT", nickname: "Second User" };
    await flush();
    expect(signal.aborted).toBe(true);
    finish({ data: { data: { nickname: "Late nickname" } } });
    await flush();
    expect(auth.mergeProfile).not.toHaveBeenCalled();
    expect(notify.success).not.toHaveBeenCalled();
    expect(document.body.textContent).not.toContain("First User");
    expect(document.body.textContent).not.toContain("Late nickname");
    expect(document.body.textContent).toContain("Second User");
  });

  const openNickname = async () => {
    document.querySelector(".role-shell__account").click();
    await flush();
    [...document.querySelectorAll(".el-dropdown-menu__item")]
      .find((el) => el.textContent.includes("修改昵称"))
      .click();
    await flush();
    return document.querySelector("#shell-nickname");
  };
  const enterNickname = async (input, value) => {
    input.value = value;
    input.dispatchEvent(new window.Event("input", { bubbles: true }));
    await flush();
  };

  it("validates empty nickname and restores the persisted value after cancel", async () => {
    await mount();
    let input = await openNickname();
    await enterNickname(input, "   ");
    document.querySelector(".role-shell-nickname-save").click();
    await flush();
    expect(
      document.querySelector(".role-shell-nickname-dialog [role=alert]"),
    ).not.toBeNull();
    expect(http.put).not.toHaveBeenCalled();
    await enterNickname(input, "Uncommitted draft");
    document.querySelector(".role-shell-nickname-cancel").click();
    await flush();
    input = await openNickname();
    expect(input.value).toBe("First User");
    expect(http.put).not.toHaveBeenCalled();
  });

  it("preserves failed nickname input and confirms a successful retry through GET", async () => {
    await mount();
    const input = await openNickname();
    await enterNickname(input, "Saved nickname");
    http.put.mockRejectedValueOnce({
      response: { data: { msg: "Unavailable" } },
    });
    document.querySelector(".role-shell-nickname-save").click();
    await flush();
    expect(input.value).toBe("Saved nickname");
    expect(
      document.querySelector(".role-shell-nickname-dialog [role=alert]").textContent,
    ).toContain("Unavailable");
    expect(auth.mergeProfile).not.toHaveBeenCalled();
    expect(http.get).not.toHaveBeenCalled();
    http.put.mockResolvedValueOnce({ data: { data: null } });
    http.get.mockResolvedValueOnce({
      data: { data: { id: 1, role: "STUDENT", nickname: "Saved nickname" } },
    });
    document.querySelector(".role-shell-nickname-save").click();
    await flush();
    expect(http.get).toHaveBeenCalledWith(
      "/auth/profile",
      expect.objectContaining({ signal: expect.anything() }),
    );
    expect(auth.mergeProfile).toHaveBeenCalledWith({
      nickname: "Saved nickname",
    });
    expect(notify.success).toHaveBeenCalledOnce();
  });

  it("keeps a concurrently updated avatar when nickname confirmation arrives late", async () => {
    await mount();
    const input = await openNickname();
    await enterNickname(input, "Saved nickname");
    let finish;
    http.put.mockResolvedValueOnce({ data: { data: null } });
    http.get.mockImplementationOnce(
      () => new Promise((resolve) => (finish = resolve)),
    );
    document.querySelector(".role-shell-nickname-save").click();
    await flush();
    const signal = http.get.mock.calls[0][1].signal;
    auth.profile.avatar = "/files/avatars/1/concurrent.png";
    auth.token = "refreshed-same-account";
    await flush();
    expect(signal.aborted).toBe(false);
    expect(input.value).toBe("Saved nickname");
    finish({
      data: {
        data: {
          id: 1,
          role: "STUDENT",
          nickname: "Saved nickname",
          avatar: "/files/avatars/1/previous.png",
        },
      },
    });
    await flush();
    expect(auth.mergeProfile).toHaveBeenCalledExactlyOnceWith({
      nickname: "Saved nickname",
    });
    expect(auth.profile.avatar).toBe("/files/avatars/1/concurrent.png");
    expect(notify.success).toHaveBeenCalledOnce();
  });

  const startAvatarConfirmation = async () => {
    await mount("STUDENT", "/me", 1440, AvatarEditor);
    host.querySelector(".avatar-edit-trigger").click();
    await flush();
    const input = document.querySelector("#account-avatar-file");
    Object.defineProperty(input, "files", {
      configurable: true,
      value: [new File(["synthetic"], "portrait.png", { type: "image/png" })],
    });
    input.dispatchEvent(new window.Event("change"));
    await flush();
    const response = {
      data: {
        code: 0,
        data: {
          id: 1,
          role: "STUDENT",
          avatar: "/files/avatars/1/saved.png",
        },
      },
    };
    let finish;
    uploadProfileAvatar.mockResolvedValueOnce(response);
    http.get.mockImplementationOnce(
      () => new Promise((resolve) => (finish = resolve)),
    );
    document.querySelector(".avatar-editor__save").click();
    await flush();
    expect(uploadProfileAvatar).toHaveBeenCalledOnce();
    expect(http.get).toHaveBeenCalledWith(
      "/api/auth/profile",
      expect.objectContaining({ signal: expect.anything() }),
    );
    return {
      finish: () => finish(response),
      signal: http.get.mock.calls[0][1].signal,
      input,
      shell: host.querySelector(".role-shell"),
    };
  };

  it("preserves the actual avatar editor and GET confirmation across same-account token refresh", async () => {
    const pending = await startAvatarConfirmation();
    auth.token = "refreshed-same-account";
    await flush();
    expect(host.querySelector(".role-shell")).toBe(pending.shell);
    expect(document.querySelector("#account-avatar-file")).toBe(pending.input);
    expect(
      document.querySelector(`img[alt="${zhCN.me.avatar.selected}"]`),
    ).not.toBeNull();
    expect(pending.signal.aborted).toBe(false);
    pending.finish();
    await flush();
    expect(auth.mergeProfile).toHaveBeenCalledExactlyOnceWith({
      avatar: "/files/avatars/1/saved.png",
    });
    expect(host.querySelector(".avatar-save-status")).not.toBeNull();
    expect(uploadProfileAvatar).toHaveBeenCalledOnce();
  });

  it.each(["id", "role", "revision"])(
    "cancels the actual avatar confirmation when account %s changes",
    async (boundary) => {
      const pending = await startAvatarConfirmation();
      if (boundary === "id") auth.profile.id = 2;
      else if (boundary === "role") auth.profile.role = "TEACHER";
      else auth.accountRevision++;
      await flush();
      expect(host.querySelector(".role-shell")).not.toBe(pending.shell);
      expect(pending.signal.aborted).toBe(true);
      pending.finish();
      await flush();
      expect(auth.mergeProfile).not.toHaveBeenCalled();
      expect(host.querySelector(".avatar-save-status")).toBeNull();
      expect(document.querySelector(".avatar-editor__save")).toBeNull();
    },
  );

  it.each([
    null,
    { id: 2, nickname: "Requested" },
    { id: 1, nickname: "Different" },
  ])(
    "does not claim nickname success for unconfirmed readback %j",
    async (profile) => {
      await mount();
      const input = await openNickname();
      await enterNickname(input, "Requested");
      http.put.mockResolvedValueOnce({
        data: { data: { id: 1, nickname: "Requested" } },
      });
      http.get.mockResolvedValueOnce({ data: { data: profile } });
      document.querySelector(".role-shell-nickname-save").click();
      await flush();
      expect(input.value).toBe("Requested");
      expect(auth.mergeProfile).not.toHaveBeenCalled();
      expect(notify.success).not.toHaveBeenCalled();
      expect(
        document.querySelector(".role-shell-nickname-dialog [role=alert]"),
      ).not.toBeNull();
    },
  );

  it("opens real account menu, changes theme and signs out without stale identity", async () => {
    await mount();
    document.querySelector(".role-shell__account").click();
    await flush();
    expect(document.querySelector(".el-dropdown-menu")).not.toBeNull();
    const theme =
      document.querySelector(".role-shell__theme-btn") ||
      document.querySelectorAll(".role-shell__actions button")[1];
    theme.click();
    await flush();
    expect(document.documentElement.dataset.theme).toBe("dark");
    const signout = [
      ...document.querySelectorAll(".el-dropdown-menu__item"),
    ].find((el) => el.textContent.includes("退出登录"));
    signout.click();
    await flush();
    expect(auth.logout).toHaveBeenCalledOnce();
    expect(router.currentRoute.value.path).toBe("/login");
    expect(document.querySelector(".role-shell")).toBeNull();
    expect(document.body.textContent).not.toContain("First User");
  });
});
