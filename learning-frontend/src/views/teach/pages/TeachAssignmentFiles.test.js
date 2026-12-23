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
vi.mock("@/utils/protectedAsset", () => ({
  openProtectedAsset: vi.fn(),
  downloadAuthenticatedAsset: vi.fn(),
}));
import {
  openProtectedAsset,
  downloadAuthenticatedAsset,
} from "@/utils/protectedAsset";
import http from "@/api/http";
import notify from "@/utils/notify";
const flush = async () => {
  for (let i = 0; i < 20; i++) await Promise.resolve();
  await nextTick();
};
const ok = (data) => ({ data: { data } });
const deferred = () => {
  let resolve;
  let reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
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
describe("teacher authenticated assignment files", () => {
  it("keeps the answer dialog on attachment refusal and shows the server error", async () => {
    const vm = mount(Detail);
    await flush();
    const item = {
      id: 11,
      content: "Answer",
      attachment: "/files/synthetic.txt",
    };
    vm.openAnswerDialog(item);
    openProtectedAsset.mockRejectedValueOnce({
      response: { data: { msg: "Denied attachment" } },
    });
    await vm.openSubmissionAttachment(item);
    expect(vm.answerDialogVisible).toBe(true);
    expect(vm.answerTarget.id).toBe(11);
    expect(notify.error).toHaveBeenCalledWith("Denied attachment");
  });
  it("suppresses a late attachment refusal after switching assignments", async () => {
    const pending = deferred();
    openProtectedAsset.mockReturnValueOnce(pending.promise);
    const vm = mount(Detail);
    await flush();
    const operation = vm.openSubmissionAttachment({
      attachment: "/files/synthetic.txt",
    });
    state.route.params.id = "20";
    pending.reject({ response: { data: { msg: "Old attachment denied" } } });
    await operation;
    expect(notify.error).not.toHaveBeenCalled();
  });
  it("binds export to the original assignment and suppresses an error after account change", async () => {
    const pending = deferred();
    downloadAuthenticatedAsset.mockReturnValueOnce(pending.promise);
    const vm = mount(Detail);
    await flush();
    const operation = vm.exportGrades();
    expect(downloadAuthenticatedAsset).toHaveBeenCalledWith(
      "/api/assignments/10/submissions/export",
      "assignment-10-grades.xlsx",
    );
    state.auth.accountRevision++;
    pending.reject({ response: { data: { msg: "Old export refused" } } });
    await operation;
    expect(notify.error).not.toHaveBeenCalled();
  });
  it("shows current export failure without fake success", async () => {
    const vm = mount(Detail);
    await flush();
    downloadAuthenticatedAsset.mockRejectedValueOnce({
      response: { data: { msg: "Export refused" } },
    });
    await vm.exportGrades();
    expect(notify.error).toHaveBeenCalledWith("Export refused");
    expect(notify.success).not.toHaveBeenCalled();
  });
});
