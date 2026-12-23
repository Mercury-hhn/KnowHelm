import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, ref } from "vue";
import http from "../api/http";
import { useStudySession } from "./useStudySession";

vi.mock("../api/http", () => ({ default: { post: vi.fn(), put: vi.fn() } }));
vi.mock("../i18n", () => ({ translate: (key) => key }));
vi.mock("../utils/notify", () => ({ default: { warning: vi.fn() } }));

const response = (status, sessionId = 1) => ({
  data: { data: { sessionId, status } },
});
const deferred = () => {
  let resolve;
  const promise = new Promise((done) => {
    resolve = done;
  });
  return { promise, resolve };
};
const settle = async () => {
  await nextTick();
  for (let index = 0; index < 30; index += 1) await Promise.resolve();
};

describe("useStudySession server state lifecycle", () => {
  const apps = [];
  const mount = (options = {}) => {
    let session;
    const app = createApp({
      setup() {
        session = useStudySession({ courseId: 10, ...options });
        return () => null;
      },
    });
    app.mount(document.createElement("div"));
    apps.push(app);
    return {
      session,
      unmount: () => {
        app.unmount();
        apps.splice(apps.indexOf(app), 1);
      },
    };
  };

  beforeEach(() => {
    vi.useFakeTimers();
    vi.spyOn(console, "warn").mockImplementation(() => {});
    vi.spyOn(console, "error").mockImplementation(() => {});
    http.post.mockReset().mockResolvedValue(response("ACTIVE"));
    http.put.mockReset().mockImplementation(async (url, payload) => {
      if (url.endsWith("/pause")) return response("PAUSED");
      if (url.endsWith("/finish")) return response(payload.status);
      return response("ACTIVE");
    });
  });

  afterEach(async () => {
    apps.splice(0).forEach((app) => app.unmount());
    await settle();
    vi.clearAllTimers();
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it("sends context and status only, leaving every accounting timestamp to the server", async () => {
    const { session } = mount({ resourceId: 20, source: "r".repeat(80) });
    await settle();
    expect(http.post).toHaveBeenCalledWith("/api/study-sessions", {
      courseId: 10,
      resourceId: 20,
      sectionId: null,
      source: "r".repeat(50),
    });
    await vi.advanceTimersByTimeAsync(60_000);
    await session.pauseSession();
    expect(session.paused.value).toBe(true);
    await session.resumeSession();
    expect(session.paused.value).toBe(false);
    await session.finishSession();
    expect(http.put.mock.calls).toEqual([
      ["/api/study-sessions/1/heartbeat", {}],
      ["/api/study-sessions/1/pause", {}],
      ["/api/study-sessions/1/resume", {}],
      ["/api/study-sessions/1/finish", { status: "COMPLETED" }],
    ]);
    expect(session.sessionId.value).toBeNull();
    expect(vi.getTimerCount()).toBe(0);
  });

  it.each(["TIMEOUT", "COMPLETED", "CANCELLED"])(
    "stops all collection on a %s heartbeat without restarting on focus",
    async (status) => {
      const { session } = mount({ autoPauseOnBlur: true });
      await settle();
      http.put.mockResolvedValueOnce(response(status));
      await vi.advanceTimersByTimeAsync(60_000);
      expect(session.sessionId.value).toBeNull();
      expect(session.status.value).toBe(status);
      expect(vi.getTimerCount()).toBe(0);
      window.dispatchEvent(new window.Event("focus"));
      document.dispatchEvent(new window.Event("click"));
      await vi.advanceTimersByTimeAsync(300_000);
      expect(http.post).toHaveBeenCalledTimes(1);
      expect(http.put).toHaveBeenCalledTimes(1);
    },
  );

  it("uses the actual pause/resume status, including terminal responses", async () => {
    const { session } = mount();
    await settle();
    http.put.mockResolvedValueOnce(response("ACTIVE"));
    await session.pauseSession();
    expect(session.paused.value).toBe(false);
    expect(session.status.value).toBe("PAUSE_FAILED");
    expect(vi.getTimerCount()).toBe(0);
    await session.pauseSession();
    http.put.mockResolvedValueOnce(response("PAUSED"));
    await session.resumeSession();
    expect(session.paused.value).toBe(true);
    expect(vi.getTimerCount()).toBe(0);
    http.put.mockResolvedValueOnce(response("TIMEOUT"));
    await session.resumeSession();
    expect(session.sessionId.value).toBeNull();
    expect(vi.getTimerCount()).toBe(0);
  });

  it("keeps collection stopped after pause or finish failure and allows explicit recovery", async () => {
    const { session } = mount();
    await settle();
    http.put.mockRejectedValueOnce(new Error("offline"));
    await session.pauseSession();
    expect(session.paused.value).toBe(false);
    expect(session.status.value).toBe("PAUSE_FAILED");
    await vi.advanceTimersByTimeAsync(60_000);
    document.dispatchEvent(new window.Event("click"));
    await settle();
    expect(http.put).toHaveBeenCalledTimes(1);
    expect(vi.getTimerCount()).toBe(0);
    await session.resumeSession();
    expect(http.put).toHaveBeenLastCalledWith(
      "/api/study-sessions/1/resume",
      {},
    );
    expect(session.status.value).toBe("ACTIVE");
    expect(vi.getTimerCount()).toBe(2);
    http.put.mockRejectedValueOnce(new Error("offline"));
    await session.finishSession();
    expect(session.sessionId.value).toBe(1);
    expect(session.status.value).toBe("FINISH_FAILED");
    expect(vi.getTimerCount()).toBe(0);
    await session.finishSession();
    expect(session.sessionId.value).toBeNull();
  });

  it("preserves a stopped retryable state when idle finish is rejected", async () => {
    const { session } = mount();
    await settle();
    http.put.mockImplementation(async (url) => {
      if (url.endsWith("/finish")) throw new Error("offline");
      return response("ACTIVE");
    });
    await vi.advanceTimersByTimeAsync(300_000);
    expect(http.put).toHaveBeenLastCalledWith("/api/study-sessions/1/finish", {
      status: "TIMEOUT",
    });
    expect(session.status.value).toBe("FINISH_FAILED");
    expect(session.sessionId.value).toBe(1);
    expect(vi.getTimerCount()).toBe(0);
    const calls = http.put.mock.calls.length;
    await vi.advanceTimersByTimeAsync(120_000);
    expect(http.put).toHaveBeenCalledTimes(calls);
    http.put.mockResolvedValueOnce(response("TIMEOUT"));
    await session.finishSession("TIMEOUT");
    expect(session.sessionId.value).toBeNull();
  });

  it("closes a late start for the old context before starting the new course", async () => {
    const first = deferred();
    http.post
      .mockReturnValueOnce(first.promise)
      .mockResolvedValueOnce(response("ACTIVE", 2));
    const courseId = ref(10);
    const { session } = mount({ courseId });
    await settle();
    courseId.value = 11;
    await settle();
    first.resolve(response("ACTIVE"));
    await settle();
    expect(http.put).toHaveBeenCalledWith("/api/study-sessions/1/finish", {
      status: "CANCELLED",
    });
    expect(http.post).toHaveBeenCalledTimes(2);
    expect(http.post.mock.calls[1][1].courseId).toBe(11);
    expect(session.sessionId.value).toBe(2);
  });

  it.each(["disabled", "invalid-context", "new-course"])(
    "preserves accrued time when closing an attached session for %s",
    async (reason) => {
      const enabled = ref(true);
      const courseId = ref(10);
      mount({ enabled, courseId });
      await settle();
      if (reason === "disabled") enabled.value = false;
      else courseId.value = reason === "invalid-context" ? null : 11;
      await settle();
      expect(http.put).toHaveBeenCalledWith("/api/study-sessions/1/finish", {
        status: "COMPLETED",
      });
    },
  );

  it.each(["disabled", "blur", "hidden"])(
    "does not report activity after a failed pause caused by %s",
    async (reason) => {
      const enabled = ref(true);
      const { session } = mount({
        enabled,
        pauseOnDisable: true,
        autoPauseOnBlur: true,
      });
      await settle();
      http.put.mockRejectedValueOnce(new Error("offline"));
      if (reason === "disabled") enabled.value = false;
      else if (reason === "blur")
        window.dispatchEvent(new window.Event("blur"));
      else {
        vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
        document.dispatchEvent(new window.Event("visibilitychange"));
      }
      await settle();
      expect(session.sessionId.value).toBe(1);
      expect(session.status.value).toBe("PAUSE_FAILED");
      expect(session.paused.value).toBe(false);
      await vi.advanceTimersByTimeAsync(180_000);
      document.dispatchEvent(new window.Event("click"));
      await settle();
      expect(http.put).toHaveBeenCalledTimes(1);
      expect(vi.getTimerCount()).toBe(0);
      if (reason === "disabled") enabled.value = true;
      else {
        if (reason === "hidden")
          vi.spyOn(document, "visibilityState", "get").mockReturnValue(
            "visible",
          );
        window.dispatchEvent(new window.Event("focus"));
      }
      await settle();
      expect(http.put).toHaveBeenLastCalledWith(
        "/api/study-sessions/1/resume",
        {},
      );
      expect(session.status.value).toBe("ACTIVE");
    },
  );

  it("closes a late start after unmount without attaching listeners or timers", async () => {
    const first = deferred();
    http.post.mockReturnValueOnce(first.promise);
    const { session, unmount } = mount();
    await settle();
    unmount();
    first.resolve(response("ACTIVE"));
    await settle();
    expect(http.put).toHaveBeenCalledWith("/api/study-sessions/1/finish", {
      status: "CANCELLED",
    });
    expect(session.sessionId.value).toBeNull();
    expect(vi.getTimerCount()).toBe(0);
  });

  it("serializes a resume behind its unfinished pause", async () => {
    const { session } = mount();
    await settle();
    const pause = deferred();
    http.put.mockReturnValueOnce(pause.promise);
    const pausing = session.pauseSession();
    await settle();
    const resuming = session.resumeSession();
    await settle();
    expect(http.put).toHaveBeenCalledTimes(1);
    pause.resolve(response("PAUSED"));
    await Promise.all([pausing, resuming]);
    expect(http.put).toHaveBeenLastCalledWith(
      "/api/study-sessions/1/resume",
      {},
    );
    expect(session.paused.value).toBe(false);
  });

  it("finishes the old paused context when the resource changes while disabled", async () => {
    const enabled = ref(true);
    const resourceId = ref(20);
    const { session } = mount({ enabled, resourceId, pauseOnDisable: true });
    await settle();
    enabled.value = false;
    await settle();
    expect(session.paused.value).toBe(true);
    resourceId.value = 21;
    await settle();
    expect(http.put).toHaveBeenLastCalledWith("/api/study-sessions/1/finish", {
      status: "COMPLETED",
    });
    expect(session.sessionId.value).toBeNull();
    expect(http.post).toHaveBeenCalledTimes(1);
    enabled.value = true;
    await settle();
    expect(http.post.mock.calls[1][1].resourceId).toBe(21);
  });

  it("can retry a failed start through an explicit resume", async () => {
    http.post.mockRejectedValueOnce(new Error("offline"));
    const { session } = mount();
    await settle();
    expect(session.sessionId.value).toBeNull();
    expect(session.status.value).toBe("ERROR");
    await session.resumeSession();
    expect(session.sessionId.value).toBe(1);
    expect(vi.getTimerCount()).toBe(2);
  });

  it("caps a custom heartbeat interval at sixty seconds", async () => {
    mount({ heartbeatInterval: 300_000 });
    await settle();
    await vi.advanceTimersByTimeAsync(60_000);
    expect(http.put).toHaveBeenCalledWith(
      "/api/study-sessions/1/heartbeat",
      {},
    );
  });
  it("same-account revision invalidates old heartbeats and retains only the new server duration", async () => {
    const accountScope = ref("2:1");
    const heartbeat = deferred();
    http.post
      .mockResolvedValueOnce({
        data: { data: { sessionId: 1, status: "ACTIVE", durationSeconds: 12 } },
      })
      .mockResolvedValueOnce({
        data: { data: { sessionId: 2, status: "ACTIVE", durationSeconds: 3 } },
      });
    const { session } = mount({ accountScope });
    await settle();
    expect(session.durationSeconds.value).toBe(12);
    http.put.mockReturnValueOnce(heartbeat.promise);
    await vi.advanceTimersByTimeAsync(60000);
    accountScope.value = "2:2";
    await settle();
    expect(session.durationSeconds.value).toBeNull();
    heartbeat.resolve({
      data: { data: { sessionId: 1, status: "PAUSED", durationSeconds: 999 } },
    });
    await settle();
    expect(session.sessionId.value).toBe(2);
    expect(session.status.value).toBe("ACTIVE");
    expect(session.durationSeconds.value).toBe(3);
  });
  it("does not retain previous-resource duration when switching context", async () => {
    const resourceId = ref(20);
    http.post
      .mockResolvedValueOnce({
        data: { data: { sessionId: 1, status: "ACTIVE", durationSeconds: 12 } },
      })
      .mockResolvedValueOnce(response("ACTIVE", 2));
    const { session } = mount({ resourceId });
    await settle();
    expect(session.durationSeconds.value).toBe(12);
    resourceId.value = 21;
    await settle();
    expect(session.sessionId.value).toBe(2);
    expect(session.durationSeconds.value).toBeNull();
  });
});
