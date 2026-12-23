/* eslint-disable vue/one-component-per-file -- minimal component stubs for the mounted view */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick } from "vue";
import ResourceStudyDetail from "./ResourceStudyDetail.vue";
import http from "../api/http";

vi.mock("../api/http", () => ({ default: { post: vi.fn(), put: vi.fn() } }));
vi.mock("../store/auth", () => ({
  useAuthStore: () => ({ token: "test-token" }),
}));
vi.mock("../i18n", () => ({ translate: (key) => key }));
vi.mock("vue-i18n", () => ({ useI18n: () => ({ t: (key) => key }) }));
vi.mock("vue-router", () => ({
  useRoute: () => ({
    params: { pathMatch: ["lesson.pdf"] },
    query: { courseId: "10" },
  }),
}));
vi.mock("../utils/notify", () => ({
  default: { warning: vi.fn(), info: vi.fn(), success: vi.fn() },
}));

const response = (status) => ({ data: { data: { sessionId: 1, status } } });
const settle = async () => {
  await nextTick();
  for (let index = 0; index < 30; index += 1) await Promise.resolve();
  await nextTick();
};

describe("resource study session lifecycle", () => {
  let app;
  let root;

  beforeEach(() => {
    vi.useFakeTimers();
    vi.spyOn(console, "error").mockImplementation(() => {});
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({ ok: false, headers: new Map() }),
    );
    localStorage.clear();
    http.post.mockReset().mockResolvedValue(response("ACTIVE"));
    http.put
      .mockReset()
      .mockImplementation(async (url, payload) =>
        response(url.endsWith("/finish") ? payload.status : "ACTIVE"),
      );
    root = document.createElement("div");
    document.body.append(root);
    app = createApp(ResourceStudyDetail);
    app.component("RouterLink", { template: "<a><slot /></a>" });
    app.component("ElSlider", { template: "<input type='range' />" });
    app.component("ElInput", { template: "<textarea />" });
    app.mount(root);
  });

  afterEach(async () => {
    app.unmount();
    await settle();
    root.remove();
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it.each(["TIMEOUT", "COMPLETED", "CANCELLED"])(
    "stops the visible timer on %s and starts again only on an explicit click",
    async (status) => {
      await settle();
      const button = root.querySelector(
        ".session-actions .action-btn--primary",
      );
      button.click();
      await settle();
      http.put.mockResolvedValueOnce(response(status));
      await vi.advanceTimersByTimeAsync(60_000);
      await settle();
      expect(button.textContent).toContain(
        "resourceStudyPage.actions.startSession",
      );
      expect(root.querySelector(".session-badge").textContent).toContain(
        "resourceStudyPage.session.status.paused",
      );
      expect(root.querySelector(".session-hint").textContent).toContain(
        "resourceStudyPage.session.hints.resume",
      );
      const stoppedAt = root.querySelector(".session-value").textContent;
      await vi.advanceTimersByTimeAsync(10_000);
      expect(root.querySelector(".session-value").textContent).toBe(stoppedAt);
      expect(http.post).toHaveBeenCalledTimes(1);
      button.click();
      await settle();
      expect(http.post).toHaveBeenCalledTimes(2);
      expect(root.querySelector(".session-badge").textContent).toContain(
        "resourceStudyPage.session.status.backend",
      );
    },
  );

  it("shows a stopped retryable state when session creation fails", async () => {
    await settle();
    http.post.mockRejectedValueOnce(new Error("offline"));
    const button = root.querySelector(".session-actions .action-btn--primary");
    button.click();
    await settle();
    expect(button.textContent).toContain(
      "resourceStudyPage.actions.startSession",
    );
    expect(root.querySelector(".session-badge").textContent).not.toContain(
      "connecting",
    );
    const stoppedAt = root.querySelector(".session-value").textContent;
    await vi.advanceTimersByTimeAsync(10_000);
    expect(root.querySelector(".session-value").textContent).toBe(stoppedAt);
    button.click();
    await settle();
    expect(http.post).toHaveBeenCalledTimes(2);
  });

  it("shows an unconfirmed pause and sends no heartbeats after a failed pause", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {});
    await settle();
    const button = root.querySelector(".session-actions .action-btn--primary");
    button.click();
    await settle();
    http.put.mockRejectedValueOnce(new Error("offline"));
    button.click();
    await settle();
    expect(root.querySelector(".session-badge").textContent).toContain(
      "resourceStudyPage.session.status.pauseUnconfirmed",
    );
    expect(root.querySelector(".session-hint").textContent).toContain(
      "resourceStudyPage.session.hints.pauseUnconfirmed",
    );
    const stoppedAt = root.querySelector(".session-value").textContent;
    await vi.advanceTimersByTimeAsync(180_000);
    expect(root.querySelector(".session-value").textContent).toBe(stoppedAt);
    expect(http.put).toHaveBeenCalledTimes(1);
    http.put.mockRejectedValueOnce(new Error("still offline"));
    button.click();
    await settle();
    expect(button.textContent).toContain(
      "resourceStudyPage.actions.startSession",
    );
    await vi.advanceTimersByTimeAsync(10_000);
    expect(root.querySelector(".session-value").textContent).toBe(stoppedAt);
    button.click();
    await settle();
    expect(http.put).toHaveBeenLastCalledWith(
      "/api/study-sessions/1/resume",
      {},
    );
    expect(root.querySelector(".session-badge").textContent).toContain(
      "resourceStudyPage.session.status.backend",
    );
  });

  it("stops the visible timer when idle finish fails and rechecks the session on explicit resume", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {});
    await settle();
    const button = root.querySelector(".session-actions .action-btn--primary");
    button.click();
    await settle();
    http.put.mockImplementation(async (url) => {
      if (url.endsWith("/finish")) throw new Error("offline");
      return response("ACTIVE");
    });
    await vi.advanceTimersByTimeAsync(300_000);
    await settle();
    expect(root.querySelector(".session-badge").textContent).toContain(
      "resourceStudyPage.session.status.finishUnconfirmed",
    );
    expect(root.querySelector(".session-hint").textContent).toContain(
      "resourceStudyPage.session.hints.finishUnconfirmed",
    );
    expect(button.textContent).toContain(
      "resourceStudyPage.actions.startSession",
    );
    const stoppedAt = root.querySelector(".session-value").textContent;
    const calls = http.put.mock.calls.length;
    await vi.advanceTimersByTimeAsync(120_000);
    expect(root.querySelector(".session-value").textContent).toBe(stoppedAt);
    expect(http.put).toHaveBeenCalledTimes(calls);
    button.click();
    await settle();
    expect(http.put).toHaveBeenLastCalledWith(
      "/api/study-sessions/1/resume",
      {},
    );
    expect(root.querySelector(".session-badge").textContent).toContain(
      "resourceStudyPage.session.status.backend",
    );
  });
});
