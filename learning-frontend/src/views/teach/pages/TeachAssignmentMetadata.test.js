/* eslint-disable vue/one-component-per-file -- Shells exercise the real page. */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import Detail from "./TeachAssignmentDetailPage.vue";

const state = vi.hoisted(() => ({ auth: null, route: null }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => state.auth }));
vi.mock("vue-router", () => ({
  useRoute: () => state.route,
  useRouter: () => ({ push: vi.fn() }),
  onBeforeRouteLeave: vi.fn(),
}));
vi.mock("vue-i18n", () => ({ useI18n: () => ({ t: (key) => key }) }));
vi.mock("@/api/http", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));
vi.mock("@/utils/notify", () => ({
  default: { success: vi.fn(), error: vi.fn(), warning: vi.fn() },
  confirmAction: vi.fn(),
}));
vi.mock("@/utils/protectedAsset", () => ({
  openProtectedAsset: vi.fn(),
  downloadAuthenticatedAsset: vi.fn(),
}));
import http from "@/api/http";

const endpoint = "/api/assignments/teaching";
const item = (id = 10, title = "Known assignment") => ({
  id,
  title,
  courseId: 1,
  courseTitle: "Known course",
});
const ok = (data) => ({ data: { data } });
const failure = (status) => ({ response: { status } });
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
const flush = async () => {
  for (let index = 0; index < 20; index++) await Promise.resolve();
  await nextTick();
};
let mounted;
let metadata;
const mount = () => {
  const host = document.createElement("div");
  document.body.append(host);
  const app = createApp(Detail);
  for (const name of ["ElDialog", "ElForm", "ElFormItem", "ElTable"])
    app.component(name, {
      template: "<div><slot/><slot name='footer'/></div>",
    });
  for (const name of ["ElTableColumn", "ElInput", "ElInputNumber", "ElButton"])
    app.component(name, { template: "<span/>" });
  app.directive("loading", {});
  app.mount(host);
  mounted = { app, host };
  return app._instance.setupState;
};
const subtitle = () =>
  mounted.host.querySelector(".hero-subtitle").textContent.trim();
const status = () => mounted.host.querySelector(".assignment-meta-status");
const changeAssignment = (id) => {
  state.route.path = `/teach/assignments/${id}`;
  state.route.params.id = String(id);
};

beforeEach(() => {
  vi.clearAllMocks();
  vi.spyOn(console, "error").mockImplementation(() => {});
  state.auth = reactive({
    accountRevision: 0,
    isAuthenticated: true,
    profile: { id: 1, role: "TEACHER" },
  });
  state.route = reactive({
    path: "/teach/assignments/10",
    params: { id: "10" },
  });
  metadata = vi.fn().mockResolvedValue(ok([item()]));
  http.get.mockImplementation((url, options) => {
    if (url === endpoint) return metadata(options);
    if (url.endsWith("/submissions"))
      return Promise.resolve(ok([{ id: 11, content: "Readable answer" }]));
    return Promise.resolve(ok(url.endsWith("/audits") ? { records: [] } : []));
  });
});
afterEach(() => {
  mounted?.app?.unmount();
  mounted?.host.remove();
  mounted = null;
  vi.restoreAllMocks();
});

describe("assignment metadata read states", () => {
  it("shows loading and unknown course while independently loaded submissions remain readable", async () => {
    const pending = deferred();
    metadata.mockReturnValue(pending.promise);
    const vm = mount();
    await flush();
    expect(status()?.getAttribute("role")).toBe("status");
    expect(status()?.textContent).toContain("common.loading");
    expect(subtitle()).toBe("—");
    expect(vm.submissions[0].content).toBe("Readable answer");
    const refresh = [
      ...mounted.host.querySelectorAll(".hero-actions button"),
    ].find((button) => button.textContent.includes("actions.refresh"));
    expect(refresh.disabled).toBe(true);
    pending.resolve(ok([item()]));
    await flush();
    expect(status()).toBeNull();
    expect(subtitle()).toBe("Known course");
    expect(refresh.disabled).toBe(false);
  });

  it.each([403, 503])(
    "shows persistent HTTP %s failure and a metadata-only GET recovery",
    async (code) => {
      metadata.mockRejectedValueOnce(failure(code));
      const vm = mount();
      await flush();
      expect(status()?.getAttribute("role")).toBe("alert");
      expect(status()?.textContent).toContain(
        code === 403
          ? "teach.resourcePreparation.forbidden"
          : "teach.assessmentWorkflow.loadFailed",
      );
      expect(subtitle()).toBe("—");
      expect(vm.submissions).toHaveLength(1);
      const callsBeforeRetry = http.get.mock.calls.length;
      status().querySelector("button").click();
      await flush();
      expect(status()).toBeNull();
      expect(mounted.host.querySelector("h1").textContent).toContain(
        "Known assignment",
      );
      expect(subtitle()).toBe("Known course");
      expect(
        http.get.mock.calls.slice(callsBeforeRetry).map(([url]) => url),
      ).toEqual([endpoint]);
      expect(http.post).not.toHaveBeenCalled();
      expect(http.put).not.toHaveBeenCalled();
      expect(http.delete).not.toHaveBeenCalled();
    },
  );

  it.each([[[]], [[item(20)]]])(
    "distinguishes successful no-match %j from a missing course",
    async (list) => {
      metadata.mockResolvedValue(ok(list));
      mount();
      await flush();
      expect(status()?.getAttribute("role")).toBe("status");
      expect(status()?.textContent).toContain("common.noData");
      expect(subtitle()).toBe("—");
      metadata.mockResolvedValue(ok([item()]));
      status().querySelector("button").click();
      await flush();
      expect(subtitle()).toBe("Known course");
    },
  );

  it.each([null, {}, { records: [] }, "invalid"])(
    "does not present malformed payload %j as a real empty result",
    async (payload) => {
      metadata.mockResolvedValue(ok(payload));
      mount();
      await flush();
      expect(status()?.getAttribute("role")).toBe("alert");
      expect(status()?.textContent).toContain(
        "teach.assessmentWorkflow.loadFailed",
      );
      expect(status()?.textContent).not.toContain("common.noData");
      expect(subtitle()).toBe("—");
    },
  );

  it.each([
    [null, "teach.assignmentDetailPage.toolbar.courseFallback"],
    [undefined, "—"],
    [1, "—"],
  ])(
    "uses course fallback only for an explicitly absent association (%s)",
    async (courseId, expected) => {
      metadata.mockResolvedValue(
        ok([{ ...item(), courseId, courseTitle: null }]),
      );
      mount();
      await flush();
      expect(status()).toBeNull();
      expect(subtitle()).toBe(expected);
    },
  );

  it("clears previously known metadata when a fresh read fails", async () => {
    const vm = mount();
    await flush();
    metadata.mockRejectedValueOnce(failure(503));
    await vm.loadAssignmentMeta();
    await flush();
    expect(vm.assignment).toBeNull();
    expect(subtitle()).toBe("—");
    expect(status()?.getAttribute("role")).toBe("alert");
  });

  it.each(["resolve", "reject"])(
    "isolates late %s across A→B→A and keeps the newest loading state",
    async (settle) => {
      const first = deferred(),
        middle = deferred(),
        last = deferred();
      metadata
        .mockReturnValueOnce(first.promise)
        .mockReturnValueOnce(middle.promise)
        .mockReturnValueOnce(last.promise);
      const vm = mount();
      changeAssignment(20);
      changeAssignment(10);
      first[settle](
        settle === "resolve" ? ok([item(10, "Old A")]) : failure(503),
      );
      middle.resolve(ok([item(20, "Old B")]));
      await flush();
      expect(vm.assignment).toBeNull();
      expect(status()?.textContent).toContain("common.loading");
      last.resolve(ok([item(10, "Newest A")]));
      await flush();
      expect(vm.assignment.title).toBe("Newest A");
      expect(status()).toBeNull();
    },
  );

  it.each(["resolve", "reject"])(
    "ignores old %s after an overlapping GET finishes first",
    async (settle) => {
      const old = deferred(),
        current = deferred();
      metadata
        .mockReturnValueOnce(old.promise)
        .mockReturnValueOnce(current.promise);
      const vm = mount();
      const reload = vm.loadAssignmentMeta();
      current.resolve(ok([item(10, "Current")]));
      await reload;
      old[settle](settle === "resolve" ? ok([item(10, "Old")]) : failure(403));
      await flush();
      expect(vm.assignment.title).toBe("Current");
      expect(status()).toBeNull();
    },
  );

  it.each(["resolve", "reject"])(
    "isolates account changes from old %s",
    async (settle) => {
      const old = deferred(),
        current = deferred();
      metadata
        .mockReturnValueOnce(old.promise)
        .mockReturnValueOnce(current.promise);
      const vm = mount();
      const oldSignal = metadata.mock.calls[0][0]?.signal;
      state.auth.accountRevision++;
      current.resolve(ok([item(10, "Account B")]));
      await flush();
      old[settle](
        settle === "resolve"
          ? ok([item(10, "Account A private")])
          : failure(403),
      );
      await flush();
      expect(vm.assignment.title).toBe("Account B");
      expect(status()).toBeNull();
      expect(oldSignal?.aborted).toBe(true);
    },
  );

  it("clears on logout and makes manual retry inert without an account", async () => {
    const pending = deferred();
    metadata.mockReturnValue(pending.promise);
    const vm = mount();
    state.auth.isAuthenticated = false;
    pending.resolve(ok([item(10, "Private old account")]));
    await flush();
    await vm.loadAssignmentMeta();
    expect(vm.assignment).toBeNull();
    expect(status()).toBeNull();
    expect(subtitle()).toBe("—");
    expect(metadata).toHaveBeenCalledTimes(1);
  });

  it.each(["resolve", "reject"])(
    "ignores %s after unmount and cancels its GET",
    async (settle) => {
      const pending = deferred();
      metadata.mockReturnValue(pending.promise);
      const vm = mount();
      const signal = metadata.mock.calls[0][0]?.signal;
      mounted.app.unmount();
      mounted.app = null;
      pending[settle](settle === "resolve" ? ok([item()]) : failure(503));
      await flush();
      expect(vm.assignment).toBeNull();
      expect(signal?.aborted).toBe(true);
    },
  );
});
