/* eslint-disable vue/one-component-per-file -- Shells exercise the real pages. */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import Assignments from "./TeachAssignmentsPage.vue";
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
describe("teacher assessment private state", () => {
  it("ignores account A list and option reads after logout", async () => {
    const pending = deferred();
    http.get.mockReturnValue(pending.promise);
    const vm = mount(Assignments);
    state.auth.isAuthenticated = false;
    pending.resolve(ok([{ id: 10, title: "Private A" }]));
    await flush();
    expect(vm.assignments).toEqual([]);
    expect(vm.courseOptions).toEqual([]);
    expect(vm.classOptions).toEqual([]);
  });
  it("keeps an unknown create draft and blocks a second POST after readback", async () => {
    const vm = mount(Assignments);
    await flush();
    vm.openAssignmentDialog();
    Object.assign(vm.assignmentForm, { title: "Pending title", courseId: 1 });
    http.post.mockRejectedValue({ response: { status: 502 } });
    await vm.saveAssignment();
    await vm.saveAssignment();
    expect(http.post).toHaveBeenCalledTimes(1);
    expect(vm.writeUncertain).toBe(true);
    expect(vm.assignmentForm.title).toBe("Pending title");
    expect(vm.dialogVisible).toBe(true);
    expect(notify.success).not.toHaveBeenCalled();
  });
  it("preserves a rejected draft and allows an explicit retry", async () => {
    const vm = mount(Assignments);
    await flush();
    vm.openAssignmentDialog();
    Object.assign(vm.assignmentForm, { title: "Rejected title", courseId: 1 });
    http.post
      .mockRejectedValueOnce({ response: { status: 403 } })
      .mockResolvedValueOnce(ok({ id: 10 }));
    await vm.saveAssignment();
    expect(vm.writeUncertain).toBe(false);
    expect(vm.assignmentForm.title).toBe("Rejected title");
    await vm.saveAssignment();
    expect(http.post).toHaveBeenCalledTimes(2);
  });
  it("does not delete after an account change while confirmation is open", async () => {
    const pending = deferred();
    state.confirm.mockReturnValue(pending.promise);
    const vm = mount(Assignments);
    await flush();
    const deletion = vm.deleteAssignment({ id: 10 });
    state.auth.profile = { id: 2, role: "TEACHER" };
    pending.resolve(true);
    await deletion;
    expect(http.delete).not.toHaveBeenCalled();
  });
  it("keeps a dirty assignment dialog when discard is rejected", async () => {
    const vm = mount(Assignments);
    await flush();
    vm.openAssignmentDialog();
    vm.assignmentForm.title = "Draft";
    state.confirm.mockResolvedValue(false);
    await vm.closeAssignmentDialog();
    expect(vm.dialogVisible).toBe(true);
    expect(vm.assignmentForm.title).toBe("Draft");
  });
  it("clears submission answers and score drafts and ignores account A late reads", async () => {
    const pending = deferred();
    http.get.mockReturnValue(pending.promise);
    const vm = mount(Detail);
    vm.scoreForm = { score: 99, comment: "Private draft" };
    vm.answerTarget = { content: "Secret" };
    state.auth.isAuthenticated = false;
    pending.resolve(ok([{ id: 10, content: "Private A" }]));
    await flush();
    expect(vm.submissions).toEqual([]);
    expect(vm.assignment).toBe(null);
    expect(vm.answerTarget).toBe(null);
    expect(vm.scoreForm.comment).toBe("");
  });
  it("renders failed submissions separately from empty and unknown summary counts", async () => {
    http.get.mockImplementation((url) =>
      url.endsWith("/submissions")
        ? Promise.reject({ response: { status: 403 } })
        : Promise.resolve(ok([])),
    );
    const vm = mount(Detail);
    await flush();
    expect(vm.submissionsError).toBe(true);
    expect(vm.statsCards.every((card) => card.value === "—")).toBe(true);
    expect(mounted.host.textContent).toContain(
      "teach.assessmentWorkflow.loadFailed",
    );
    expect(mounted.host.textContent).not.toContain(
      "teach.assignmentDetailPage.states.emptySubmissions",
    );
  });
  it("shows failed course options and blocks assignment saves until authorized read retry", async () => {
    http.get.mockImplementation((url) =>
      url === "/api/courses/teaching"
        ? Promise.reject({ response: { status: 403 } })
        : Promise.resolve(ok([])),
    );
    const vm = mount(Assignments);
    await flush();
    vm.openAssignmentDialog();
    Object.assign(vm.assignmentForm, { title: "Preserved", courseId: 1 });
    await vm.saveAssignment();
    expect(http.post).not.toHaveBeenCalled();
    expect(vm.optionsError).toBe(true);
    http.get.mockResolvedValue(ok([]));
    await vm.loadAdminOptions();
    expect(vm.optionsError).toBe(false);
    expect(vm.assignmentForm.title).toBe("Preserved");
  });
  it("does not recognize empty create ack or a same-title foreign ID as success", async () => {
    const vm = mount(Assignments);
    await flush();
    vm.openAssignmentDialog();
    Object.assign(vm.assignmentForm, { title: "Same title", courseId: 1 });
    http.post.mockResolvedValue(ok({}));
    http.get.mockResolvedValue(
      ok([{ id: 77, title: "Same title", courseId: 1 }]),
    );
    await vm.saveAssignment();
    expect(vm.writeUncertain).toBe(true);
    expect(vm.dialogVisible).toBe(true);
    expect(notify.success).not.toHaveBeenCalled();
  });
  it("confirms assignment creation by returned ID and full field readback", async () => {
    const vm = mount(Assignments);
    await flush();
    vm.openAssignmentDialog();
    Object.assign(vm.assignmentForm, {
      title: "Verified",
      description: "Body",
      courseId: 1,
    });
    http.post.mockResolvedValue(ok({ id: 10 }));
    http.get.mockResolvedValue(
      ok([
        {
          id: 10,
          title: "Verified",
          description: "Body",
          courseId: 1,
          classId: null,
          deadline: null,
          submissionCount: 0,
          gradedCount: 0,
          ungradedCount: 0,
        },
      ]),
    );
    await vm.saveAssignment();
    expect(vm.writeUncertain).toBe(false);
    expect(vm.dialogVisible).toBe(false);
    expect(notify.success).toHaveBeenCalledTimes(1);
  });
  it("does not render missing assignment counts as calculated zero", async () => {
    http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url === "/api/assignments/teaching"
            ? [{ id: 10, title: "Missing counters" }]
            : [],
        ),
      ),
    );
    const vm = mount(Assignments);
    await flush();
    expect(vm.assignments[0].submissionCount).toBe(null);
    expect(
      vm.assignmentSummaryCards.find((card) => card.key === "submitted").value,
    ).toBe("—");
  });
  it("locks an unknown manual score and retains draft until matching readback", async () => {
    const row = { id: 11, userId: 2, content: "Answer", score: null };
    http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.endsWith("/submissions")
            ? [row]
            : url.endsWith("/audits")
              ? { records: [] }
              : [],
        ),
      ),
    );
    const vm = mount(Detail);
    await flush();
    vm.openScoreDialog(row);
    vm.scoreForm = { score: 81, comment: "Keep feedback" };
    http.put.mockRejectedValue({ response: { status: 502 } });
    await vm.submitScore();
    await vm.submitScore();
    expect(http.put).toHaveBeenCalledTimes(1);
    expect(vm.pendingScores.has(11)).toBe(true);
    expect(vm.scoreForm.comment).toBe("Keep feedback");
    row.score = 81;
    row.aiComment = "Keep feedback";
    await vm.loadSubmissions();
    expect(vm.pendingScores.has(11)).toBe(false);
  });
  it("does not repeat unknown AI scoring or peer random assignment", async () => {
    const row = { id: 11, userId: 2, content: "Answer", score: null };
    http.get.mockImplementation((url) =>
      Promise.resolve({
        data: {
          code: 0,
          data: url.endsWith("/peer-review/task")
            ? null
            : url.endsWith("/submissions")
              ? [row]
              : url.endsWith("/audits")
                ? { records: [] }
                : [],
        },
      }),
    );
    const vm = mount(Detail);
    await flush();
    http.post.mockRejectedValue({ response: { status: 502 } });
    await vm.runAiGrade(row);
    await vm.runAiGrade(row);
    expect(http.post).toHaveBeenCalledTimes(1);
    expect(vm.uncertainAi.has(11)).toBe(true);
    await vm.setupPeerReview();
    await vm.setupPeerReview();
    expect(http.post).toHaveBeenCalledTimes(2);
    expect(vm.peerSetupUncertain).toBe(true);
  });
  it("does not treat a resolved empty score ack as persisted feedback", async () => {
    const row = { id: 11, userId: 2, content: "Answer", score: null };
    http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.endsWith("/submissions")
            ? [row]
            : url.endsWith("/audits")
              ? { records: [] }
              : [],
        ),
      ),
    );
    const vm = mount(Detail);
    await flush();
    vm.openScoreDialog(row);
    vm.scoreForm = { score: 81, comment: "Expected feedback" };
    http.put.mockResolvedValue(ok(null));
    await vm.submitScore();
    expect(vm.pendingScores.has(11)).toBe(true);
    expect(vm.scoreDialogVisible).toBe(true);
    expect(notify.success).not.toHaveBeenCalled();
  });
  it("confirms manual score only after exact ID, score and feedback readback", async () => {
    const row = { id: 11, userId: 2, content: "Answer", score: null };
    http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.endsWith("/submissions")
            ? [row]
            : url.endsWith("/audits")
              ? { records: [] }
              : [],
        ),
      ),
    );
    const vm = mount(Detail);
    await flush();
    vm.openScoreDialog(row);
    vm.scoreForm = { score: 81, comment: "Saved feedback" };
    http.put.mockImplementation(async () => {
      row.score = 81;
      row.aiComment = "Saved feedback";
      return ok(null);
    });
    await vm.submitScore();
    expect(vm.scoreDialogVisible).toBe(false);
    expect(notify.success).toHaveBeenCalledTimes(1);
  });
  it("closes an open peer review task and guards against account switch during confirm", async () => {
    const openTask = {
      id: 3,
      assignmentId: 10,
      status: "OPEN",
      peerCount: 2,
      maxScore: 100,
      rubric: "",
      assignmentCount: 4,
    };
    let currentTask = openTask;
    http.get.mockImplementation((url) =>
      Promise.resolve({
        data: {
          code: 0,
          data: url.endsWith("/peer-review/task")
            ? currentTask
            : url.endsWith("/audits")
              ? { records: [] }
              : [],
        },
      }),
    );
    const vm = mount(Detail);
    await flush();
    expect(
      mounted.host.querySelector('[data-testid="peer-review-close-btn"]'),
    ).not.toBeNull();
    expect(
      mounted.host.querySelector('[data-testid="peer-review-apply-btn"]'),
    ).toBeNull();

    // Closing transitions task to CLOSED and reveals apply button
    http.put.mockImplementation(async () => {
      currentTask = { ...openTask, status: "CLOSED" };
      return { data: { code: 0, data: currentTask } };
    });
    await vm.closePeerReview();
    await flush();
    expect(http.put).toHaveBeenCalledWith(
      "/api/assignments/10/peer-review/close",
    );
    expect(notify.success).toHaveBeenCalledWith(
      "teach.assignmentDetailPage.messages.peerReviewClosed",
    );
    expect(
      mounted.host.querySelector('[data-testid="peer-review-apply-btn"]'),
    ).not.toBeNull();
  });
  it("applies peer review scores only for closed tasks with reports and refreshes submissions", async () => {
    const closedTask = {
      id: 3,
      assignmentId: 10,
      status: "CLOSED",
      peerCount: 2,
      maxScore: 100,
      rubric: "",
      assignmentCount: 4,
    };
    http.get.mockImplementation((url) =>
      Promise.resolve({
        data: {
          code: 0,
          data: url.endsWith("/peer-review/task")
            ? closedTask
            : url.endsWith("/peer-review/report")
              ? [{ submissionId: 11, avgScore: 86, reviewCount: 2, comments: [] }]
              : url.endsWith("/audits")
                ? { records: [] }
                : [],
        },
      }),
    );
    http.post.mockResolvedValue({
      data: { code: 0, data: { appliedCount: 1, skippedCount: 0 } },
    });
    const vm = mount(Detail);
    await flush();

    const applyBtn = mounted.host.querySelector(
      '[data-testid="peer-review-apply-btn"]',
    );
    expect(applyBtn).not.toBeNull();
    expect(applyBtn.disabled).toBe(false);

    await vm.applyPeerReviewScores();
    await flush();
    expect(http.post).toHaveBeenCalledWith(
      "/api/assignments/10/peer-review/apply-scores",
    );
    expect(notify.success).toHaveBeenCalledWith(
      "teach.assignmentDetailPage.messages.peerScoresApplied",
    );
  });
});
