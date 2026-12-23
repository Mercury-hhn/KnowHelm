/* eslint-disable vue/one-component-per-file -- Shells exercise the real pages. */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import Detail from "./TeachAssignmentDetailPage.vue";
const state = vi.hoisted(() => ({ auth: null, route: null, confirm: vi.fn() }));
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
  confirmAction: (...args) => state.confirm(...args),
}));
import http from "@/api/http";
import notify from "@/utils/notify";
const flush = async () => {
  for (let i = 0; i < 20; i++) await Promise.resolve();
  await nextTick();
};
const ok = (data) => ({ data: { data } });
const deferred = () => {
  let resolve;
  const promise = new Promise((a) => {
    resolve = a;
  });
  return { promise, resolve };
};
let mounted;
const mount = (component) => {
  const host = document.createElement("div");
  document.body.append(host);
  const app = createApp(component);
  for (const name of ["ElDialog", "ElForm", "ElFormItem", "ElTable"])
    app.component(name, {
      template: "<div><slot/><slot name='footer'/></div>",
    });
  for (const name of [
    "ElTableColumn",
    "ElInput",
    "ElInputNumber",
    "ElButton",
    "ElSelect",
    "ElOption",
    "ElDatePicker",
    "RouterLink",
  ])
    app.component(name, { template: "<span/>" });
  app.directive("loading", {});
  app.mount(host);
  mounted = { app, host };
  return app._instance.setupState;
};
beforeEach(() => {
  vi.clearAllMocks();
  state.confirm.mockResolvedValue(true);
  state.auth = reactive({
    accountRevision: 0,
    isAuthenticated: true,
    profile: { id: 1, role: "TEACHER" },
  });
  state.route = reactive({
    path: "/teach/assignments/10",
    params: { id: "10" },
  });
  http.get.mockImplementation((url) =>
    Promise.resolve(ok(url.endsWith("/audits") ? { records: [] } : [])),
  );
});
afterEach(() => {
  mounted?.app.unmount();
  mounted?.host.remove();
  mounted = null;
});
describe("teacher peer task read-only recovery", () => {
  const task = (overrides = {}) => ({
    id: 31,
    assignmentId: 10,
    status: "OPEN",
    peerCount: 2,
    maxScore: 100,
    rubric: null,
    assignmentCount: 2,
    ...overrides,
  });
  const reads = (current) =>
    http.get.mockImplementation((url) =>
      Promise.resolve({
        data: {
          code: 0,
          data: url.endsWith("/peer-review/task")
            ? current()
            : url.endsWith("/audits")
              ? { records: [] }
              : [],
        },
      }),
    );
  it("confirms unknown setup via unique task despite empty report", async () => {
    let current = null;
    reads(() => current);
    const vm = mount(Detail);
    await flush();
    http.post.mockImplementation(async () => {
      current = task();
      throw { response: { status: 502 } };
    });
    await vm.setupPeerReview();
    expect(vm.peerSetupUncertain).toBe(false);
    expect(vm.peerTask.id).toBe(31);
    expect(vm.peerTaskNotice).toBe("teach.peerTaskState.readbackMatched");
    await vm.setupPeerReview();
    expect(http.post).toHaveBeenCalledTimes(1);
    expect(vm.peerReviewReport).toEqual([]);
    expect(notify.success).not.toHaveBeenCalled();
  });
  it.each([null, { assignmentCount: 0 }, { peerCount: 1 }])(
    "retains missing, empty or mismatched state: %j",
    async (override) => {
      let current = null;
      reads(() => current);
      const vm = mount(Detail);
      await flush();
      http.post.mockImplementation(async () => {
        current = override === null ? null : task(override);
        throw { response: { status: 502 } };
      });
      await vm.setupPeerReview();
      await vm.loadPeerTaskState();
      await vm.setupPeerReview();
      expect(vm.peerSetupUncertain).toBe(true);
      expect(http.post).toHaveBeenCalledTimes(1);
      expect(notify.success).not.toHaveBeenCalled();
    },
  );
  it("recovers a legacy empty task using its existing rules", async () => {
    let current = task({
      peerCount: 1,
      maxScore: 50,
      rubric: "Original rules",
      assignmentCount: 0,
    });
    reads(() => current);
    const vm = mount(Detail);
    await flush();
    http.post.mockImplementation(async (url, body) => {
      expect(body).toEqual({
        peerCount: 1,
        maxScore: 50,
        rubric: "Original rules",
      });
      current = { ...current, assignmentCount: 2 };
      throw { response: { status: 502 } };
    });
    await vm.setupPeerReview();
    expect(vm.peerSetupUncertain).toBe(false);
    expect(vm.peerTask.maxScore).toBe(50);
    expect(vm.peerTaskNotice).toBe("teach.peerTaskState.readbackMatched");
    expect(http.post).toHaveBeenCalledTimes(1);
  });
  it("reads CLOSED without reallocating", async () => {
    let current = null;
    reads(() => current);
    const vm = mount(Detail);
    await flush();
    http.post.mockImplementation(async () => {
      current = task({ status: "CLOSED" });
      throw { response: { status: 502 } };
    });
    await vm.setupPeerReview();
    await vm.setupPeerReview();
    expect(vm.peerSetupUncertain).toBe(false);
    expect(vm.peerTask.status).toBe("CLOSED");
    expect(vm.peerTaskNotice).toBe("teach.peerTaskState.closed");
    expect(http.post).toHaveBeenCalledTimes(1);
    expect(notify.success).not.toHaveBeenCalled();
  });
  it("retains uncertainty after denied GET, then only reads to recover", async () => {
    reads(() => null);
    const vm = mount(Detail);
    await flush();
    http.post.mockRejectedValue({ response: { status: 502 } });
    http.get.mockRejectedValue({ response: { status: 403 } });
    await vm.setupPeerReview();
    expect(vm.peerTaskError).toBe(true);
    expect(vm.peerSetupUncertain).toBe(true);
    reads(() => task());
    await vm.loadPeerTaskState();
    expect(vm.peerSetupUncertain).toBe(false);
    expect(vm.peerTaskError).toBe(false);
    expect(http.post).toHaveBeenCalledTimes(1);
  });
  it("blocks setup after initial GET failure until successful read retry", async () => {
    http.get.mockRejectedValue({ response: { status: 403 } });
    const vm = mount(Detail);
    await flush();
    await vm.setupPeerReview();
    expect(http.post).not.toHaveBeenCalled();
    expect(vm.peerTaskError).toBe(true);
    reads(() => null);
    await vm.loadPeerTaskState();
    http.post.mockRejectedValue({ response: { status: 403 } });
    await vm.setupPeerReview();
    expect(http.post).toHaveBeenCalledTimes(1);
  });
  it.each(["denied", "mismatch"])(
    "normal setup acknowledgement needs matching GET: %s",
    async (mode) => {
      reads(() => null);
      const vm = mount(Detail);
      await flush();
      http.post.mockResolvedValue({ data: { code: 0, data: task() } });
      if (mode === "denied")
        http.get.mockRejectedValue({ response: { status: 403 } });
      else reads(() => task({ id: 32 }));
      await vm.setupPeerReview();
      await vm.setupPeerReview();
      expect(vm.peerSetupUncertain).toBe(true);
      expect(notify.success).not.toHaveBeenCalled();
      expect(http.post).toHaveBeenCalledTimes(1);
      reads(() => task());
      await vm.loadPeerTaskState();
      expect(vm.peerSetupUncertain).toBe(false);
    },
  );
  it("ignores late task state after account switch", async () => {
    reads(() => null);
    const vm = mount(Detail);
    await flush();
    const pending = deferred();
    let calls = 0;
    http.get.mockImplementation((url) =>
      url.endsWith("/peer-review/task") && ++calls === 1
        ? pending.promise
        : Promise.resolve({ data: { code: 0, data: null } }),
    );
    const request = vm.loadPeerTaskState();
    state.auth.accountRevision++;
    pending.resolve({ data: { code: 0, data: task() } });
    await request;
    await flush();
    expect(vm.peerTask).toBeNull();
    expect(vm.peerTaskNotice).toBe("");
  });
});
