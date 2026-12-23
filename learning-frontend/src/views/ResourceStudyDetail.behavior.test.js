import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import ResourceStudyDetail from "./ResourceStudyDetail.vue";
import http from "../api/http";
import notify from "../utils/notify";
import { loadProtectedAsset } from "../utils/protectedAsset";
const state = vi.hoisted(() => ({ route: null, auth: null }));
vi.mock("vue-router", () => ({ useRoute: () => state.route }));
vi.mock("../store/auth", () => ({ useAuthStore: () => state.auth }));
vi.mock("../api/http", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));
vi.mock("vue-i18n", () => ({ useI18n: () => ({ t: (key) => key }) }));
vi.mock("../i18n", () => ({ translate: (key) => key }));
vi.mock("../utils/notify", () => ({
  default: { success: vi.fn(), warning: vi.fn(), info: vi.fn() },
}));
vi.mock("../utils/protectedAsset", () => ({
  loadProtectedAsset: vi.fn(),
  downloadAuthenticatedAsset: vi.fn(),
}));
const settle = async () => {
  for (let i = 0; i < 25; i++) await Promise.resolve();
  await nextTick();
};
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((r, j) => {
    resolve = r;
    reject = j;
  });
  return { promise, resolve, reject };
};
const previewFailure = (status) =>
  Object.assign(new Error(status ? `HTTP ${status}` : "Network unavailable"), {
    ...(status ? { response: { status } } : {}),
  });
describe("resource evidence and isolation", () => {
  let app, root;
  beforeEach(async () => {
    state.route = reactive({
      params: { pathMatch: ["lesson.pdf"] },
      query: { courseId: "1", sectionId: "101", resourceId: "501" },
    });
    state.auth = reactive({
      token: "mock",
      profile: { id: 2, role: "STUDENT" },
      accountRevision: 1,
    });
    localStorage.clear();
    vi.clearAllMocks();
    http.get.mockImplementation(async (url) => ({
      data: {
        data: url.includes("quizzes")
          ? [
              { id: 9, title: "Actual published quiz", status: "PUBLISHED" },
              { id: 10, title: "Unpublished", status: "DRAFT" },
            ]
          : [],
      },
    }));
    http.put.mockResolvedValue({ data: { data: null } });
    loadProtectedAsset.mockImplementation(async () => ({
      url: "blob:current",
      revoke: vi.fn(),
    }));
    root = document.createElement("div");
    document.body.append(root);
    app = createApp(ResourceStudyDetail);
    app.component("RouterLink", { template: "<a><slot /></a>" });
    vi.spyOn(console, "error").mockImplementation(() => {});
    vi.spyOn(console, "warn").mockImplementation(() => {});
  });
  const mount = async () => {
    app.mount(root);
    await settle();
  };
  const complete = () =>
    Array.from(root.querySelectorAll("button"))
      .find((b) =>
        b.textContent.includes("resourceStudyPage.evidence.reportComplete"),
      )
      .click();
  const retryPreview = () =>
    root
      .querySelector(".preview-empty--warning .candidate-links button")
      .click();
  const expectUnavailable = (message) => {
    expect(
      root.querySelector(".preview-panel .panel-status").classList,
    ).toContain("is-unavailable");
    expect(root.querySelector(".preview-empty--warning > p").textContent).toBe(
      message,
    );
    expect(
      root.querySelector(
        ".preview-panel iframe, .preview-panel video, .preview-panel audio",
      ),
    ).toBeNull();
    expect(http.post).not.toHaveBeenCalled();
    expect(http.put).not.toHaveBeenCalled();
    expect(notify.success).not.toHaveBeenCalled();
  };
  afterEach(async () => {
    app.unmount();
    await settle();
    root.remove();
    vi.restoreAllMocks();
    localStorage.clear();
  });
  it("does not restore local completion or demo scores and exposes only published real quiz", async () => {
    localStorage.setItem(
      "learning:resource:lesson.pdf",
      JSON.stringify({ progress: 100, quizScore: 100, quizSubmitted: true }),
    );
    await mount();
    expect(root.querySelector(".hero-stats").textContent).not.toContain("100%");
    expect(root.querySelectorAll(".quiz-option")).toHaveLength(0);
    expect(root.querySelector(".quiz-panel").textContent).toContain(
      "Actual published quiz",
    );
    expect(root.textContent).not.toContain("Unpublished");
  });
  it("failed completion retains unconfirmed state and never announces success", async () => {
    http.put.mockRejectedValue(new Error("offline"));
    await mount();
    complete();
    await settle();
    expect(root.querySelector(".hero-stats").textContent).not.toContain("100%");
    expect(notify.success).not.toHaveBeenCalled();
    expect(notify.warning).toHaveBeenCalledWith(
      "resourceStudyPage.evidence.unconfirmed",
    );
  });
  it("successful manual report waits for the real write and re-read", async () => {
    const write = deferred();
    http.put.mockReturnValue(write.promise);
    await mount();
    complete();
    await settle();
    expect(notify.success).not.toHaveBeenCalled();
    http.get.mockResolvedValueOnce({ data: { data: { 101: 100 } } });
    write.resolve({ data: { data: null } });
    await settle();
    expect(http.get).toHaveBeenCalledWith("/api/progress/course/1", {
      headers: { "Cache-Control": "no-cache" },
    });
    expect(root.querySelector(".hero-stats").textContent).toContain("100%");
    expect(notify.success).toHaveBeenCalledTimes(1);
  });
  it("late completion of previous resource cannot mutate current state", async () => {
    const write = deferred();
    http.put.mockReturnValue(write.promise);
    await mount();
    complete();
    await settle();
    state.route.params.pathMatch = ["second.pdf"];
    state.route.query.resourceId = "502";
    await settle();
    write.resolve({ data: { data: null } });
    await settle();
    expect(root.querySelector(".hero-stats").textContent).not.toContain("100%");
    expect(notify.success).not.toHaveBeenCalled();
  });
  it("late asset is revoked after a resource switch and does not replace the current URL", async () => {
    const pending = deferred(),
      revoke = vi.fn();
    loadProtectedAsset.mockReturnValueOnce(pending.promise);
    await mount();
    state.route.params.pathMatch = ["second.pdf"];
    await settle();
    pending.resolve({ url: "blob:old", revoke });
    await settle();
    expect(revoke).toHaveBeenCalledTimes(1);
    expect(root.querySelector("iframe").getAttribute("src")).toBe(
      "blob:current",
    );
  });
  it("same-ID account revision aborts pending requests and revokes previous-account blobs", async () => {
    const revoke = vi.fn();
    loadProtectedAsset.mockResolvedValueOnce({
      url: "blob:old-account",
      revoke,
    });
    await mount();
    const signal = loadProtectedAsset.mock.calls[0][1].signal;
    state.auth.accountRevision++;
    await settle();
    expect(signal.aborted).toBe(true);
    expect(revoke).toHaveBeenCalledTimes(1);
    expect(root.querySelector("iframe").getAttribute("src")).toBe(
      "blob:current",
    );
  });
  it("keeps an exact-resource 404 unavailable instead of promoting a fallback 403 to an enrollment failure", async () => {
    state.route.query.sourceUrl = "/files/exact.pdf";
    loadProtectedAsset.mockImplementation(async (url) => {
      throw previewFailure(url === "/files/exact.pdf" ? 404 : 403);
    });
    await mount();
    expect(loadProtectedAsset.mock.calls[0][0]).toBe("/files/exact.pdf");
    expect(
      loadProtectedAsset.mock.calls.some(
        ([url]) => url === "/files/resources/lesson.pdf",
      ),
    ).toBe(true);
    expectUnavailable("resourceStudyPage.messages.previewUnavailable");
  });
  it.each([
    [403, "resourceStudyPage.evidence.forbidden"],
    [401, "resourceStudyPage.messages.previewUnavailable"],
  ])(
    "keeps a primary %s refusal closed even when a different fallback could load",
    async (status, message) => {
      loadProtectedAsset.mockRejectedValueOnce(previewFailure(status));
      await mount();
      expectUnavailable(message);
      expect(loadProtectedAsset).toHaveBeenCalledTimes(1);
    },
  );
  it("does not relabel an exact-resource network failure as a fallback permission denial", async () => {
    loadProtectedAsset.mockImplementation(async (url) => {
      throw previewFailure(url === "/files/lesson.pdf" ? undefined : 403);
    });
    await mount();
    expectUnavailable("resourceStudyPage.messages.previewUnavailable");
  });
  it("preserves legacy fallback recovery after a primary missing file without inventing progress", async () => {
    loadProtectedAsset.mockRejectedValueOnce(previewFailure(404));
    await mount();
    expect(root.querySelector("iframe").getAttribute("src")).toBe(
      "blob:current",
    );
    expect(
      root.querySelector(".preview-panel .panel-status").classList,
    ).toContain("is-ready");
    expect(http.post).not.toHaveBeenCalled();
    expect(http.put).not.toHaveBeenCalled();
  });
  it("uses the current primary failure on retry and waits for actual recovered media before ready", async () => {
    loadProtectedAsset.mockImplementation(async (url) => {
      throw previewFailure(url === "/files/lesson.pdf" ? 404 : 403);
    });
    await mount();
    expectUnavailable("resourceStudyPage.messages.previewUnavailable");
    loadProtectedAsset.mockRejectedValue(previewFailure(403));
    retryPreview();
    await settle();
    expectUnavailable("resourceStudyPage.evidence.forbidden");
    const recovery = deferred();
    loadProtectedAsset.mockReturnValue(recovery.promise);
    retryPreview();
    await settle();
    expect(
      root.querySelector(".preview-panel .panel-status").classList,
    ).toContain("is-loading");
    expect(root.querySelector("iframe")).toBeNull();
    recovery.resolve({ url: "blob:recovered", revoke: vi.fn() });
    await settle();
    expect(root.querySelector("iframe").getAttribute("src")).toBe(
      "blob:recovered",
    );
    expect(http.post).not.toHaveBeenCalled();
    expect(http.put).not.toHaveBeenCalled();
    expect(root.querySelector(".hero-stats").textContent).not.toContain("100%");
  });
  it("ignores a late fallback permission failure after a resource switch", async () => {
    const fallback = deferred();
    loadProtectedAsset.mockImplementation(async (url) => {
      if (url === "/files/lesson.pdf") throw previewFailure(404);
      if (url === "/files/resources/lesson.pdf") return fallback.promise;
      return { url: "blob:second", revoke: vi.fn() };
    });
    await mount();
    state.route.params.pathMatch = ["second.pdf"];
    await settle();
    fallback.reject(previewFailure(403));
    await settle();
    expect(root.querySelector("iframe").getAttribute("src")).toBe(
      "blob:second",
    );
    expect(root.querySelector(".preview-empty--warning")).toBeNull();
    expect(http.post).not.toHaveBeenCalled();
    expect(http.put).not.toHaveBeenCalled();
  });
  it.each(["resource", "account"])(
    "ignores a late failed retry after a %s change",
    async (change) => {
      loadProtectedAsset.mockRejectedValue(previewFailure(404));
      await mount();
      expectUnavailable("resourceStudyPage.messages.previewUnavailable");
      const retried = deferred();
      loadProtectedAsset.mockReturnValueOnce(retried.promise);
      retryPreview();
      await settle();
      const oldSignal = loadProtectedAsset.mock.calls.at(-1)[1].signal;
      loadProtectedAsset.mockResolvedValue({
        url: "blob:new-scope",
        revoke: vi.fn(),
      });
      if (change === "resource") state.route.params.pathMatch = ["second.pdf"];
      else state.auth.accountRevision++;
      await settle();
      expect(oldSignal.aborted).toBe(true);
      retried.reject(previewFailure(403));
      await settle();
      expect(root.querySelector("iframe").getAttribute("src")).toBe(
        "blob:new-scope",
      );
      expect(root.querySelector(".preview-empty--warning")).toBeNull();
      expect(http.post).not.toHaveBeenCalled();
      expect(http.put).not.toHaveBeenCalled();
    },
  );
});
