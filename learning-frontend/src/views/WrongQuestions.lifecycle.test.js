import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import WrongQuestions from "./WrongQuestions.vue";
const { http, auth, route, guards, notify } = vi.hoisted(() => ({
  http: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
  auth: {},
  route: {},
  guards: {},
  notify: { error: vi.fn(), warning: vi.fn(), success: vi.fn() },
}));
vi.mock("@/api/http", () => ({ default: http }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth.state }));
vi.mock("vue-router", () => ({
  useRouter: () => ({ push: vi.fn() }),
  useRoute: () => route.state,
  onBeforeRouteLeave: (guard) => {
    guards.leave = guard;
  },
  onBeforeRouteUpdate: (guard) => {
    guards.update = guard;
  },
}));
vi.mock("@/utils/notify", () => ({ default: notify }));
vi.mock("element-plus", () => ({
  ElMessageBox: { confirm: vi.fn(() => Promise.resolve()) },
}));
const apps = [];
const ok = (data) => ({ data: { data } });
const question = (id = 41, title = "Current question") => ({
  id,
  courseId: 7,
  mastered: false,
  questionContent: title,
});
const deferred = () => {
  let resolve;
  const promise = new Promise((done) => {
    resolve = done;
  });
  return { promise, resolve };
};
const flush = async () => {
  for (let i = 0; i < 12; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
async function mount() {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp(WrongQuestions);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {},
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.config.warnHandler = () => {};
  app.component("RouterLink", { template: "<a><slot /></a>" });
  const vm = app.mount(host);
  apps.push(app);
  await flush();
  return { host, state: vm.$.setupState };
}
beforeEach(() => {
  Object.values(http).forEach((mock) => mock.mockReset());
  Object.values(notify).forEach((mock) => mock.mockReset());
  auth.state = reactive({
    isAuthenticated: true,
    accountRevision: 0,
    profile: { id: 1 },
  });
  route.state = reactive({ query: { courseId: "7" } });
  http.get.mockImplementation((url) =>
    Promise.resolve(ok(url.endsWith("enrollments") ? [] : [question()])),
  );
});
afterEach(() => {
  apps.splice(0).forEach((app) => app.unmount());
  document.body.innerHTML = "";
  vi.restoreAllMocks();
});
describe("wrong question business lifecycle", () => {
  it("uses real IDs and course filters; no fabricated writable ID or zero statistics on failure", async () => {
    const { host } = await mount();
    expect(http.get).toHaveBeenCalledWith(
      "/api/learn/wrong-questions",
      expect.objectContaining({ params: { courseId: "7" } }),
    );
    expect(host.textContent).toContain("Current question");
    http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(url.endsWith("enrollments") ? [] : [{ questionContent: "Invalid" }]),
      ),
    );
    route.state.query.courseId = "8";
    await flush();
    expect(host.querySelector('[role="alert"]')).not.toBeNull();
    expect(host.querySelectorAll(".question-card")).toHaveLength(0);
    expect(
      host.querySelector(".student-metric-rail__value").textContent,
    ).toContain("--");
  });
  it("clears private data and rejects a previous account's delayed response", async () => {
    const old = deferred();
    http.get.mockImplementation((url) =>
      url.endsWith("enrollments") ? Promise.resolve(ok([])) : old.promise,
    );
    const { host } = await mount();
    http.get.mockResolvedValue(ok([question(42, "New account")]));
    auth.state.accountRevision++;
    await flush();
    old.resolve(ok([question(41, "Old private data")]));
    await flush();
    expect(host.textContent).toContain("New account");
    expect(host.textContent).not.toContain("Old private data");
    auth.state.isAuthenticated = false;
    await flush();
    expect(host.textContent).not.toContain("New account");
  });
  it("blocks duplicate writes and does not advance a review when mastery fails", async () => {
    const { state } = await mount();
    await state.startReview();
    await state.revealReviewAnswer();
    const update = deferred();
    http.put.mockReturnValue(update.promise);
    const a = state.markMasteredInReview();
    const b = state.markMasteredInReview();
    expect(http.put).toHaveBeenCalledTimes(1);
    update.resolve(Promise.reject({ response: { status: 403 } }));
    await Promise.all([a, b]);
    expect(state.reviewMode).toBe(true);
    expect(state.currentReviewQuestion.mastered).toBe(false);
    http.put.mockResolvedValue(ok(null));
    http.get.mockResolvedValue(ok([{ ...question(), mastered: true }]));
    await state.markMasteredInReview();
    await flush();
    expect(state.reviewMode).toBe(false);
  });
  it("preserves drafts, gates departure and refuses a success notification for a missing save result", async () => {
    const { state } = await mount();
    state.createForm.courseId = "7";
    state.createForm.questionContent = "Draft";
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(false);
    expect(guards.leave()).toBe(false);
    expect(guards.update()).toBe(false);
    expect(confirm).toHaveBeenCalled();
    state.showCreateDialog = false;
    state.showCreateDialog = true;
    expect(state.createForm.questionContent).toBe("Draft");
    const save = deferred();
    http.post.mockReturnValue(save.promise);
    const a = state.createQuestion();
    const b = state.createQuestion();
    expect(http.post).toHaveBeenCalledTimes(1);
    save.resolve(ok(null));
    await Promise.all([a, b]);
    await flush();
    expect(notify.success).not.toHaveBeenCalled();
    expect(state.createForm.questionContent).toBe("Draft");
    expect(state.createUncertain).toBe(true);
    await state.createQuestion();
    expect(http.post).toHaveBeenCalledTimes(1);
  });
  it("deduplicates the persisted ID returned by server content matching and retains unknown mastery", async () => {
    const { state, host } = await mount();
    state.createForm.courseId = "7";
    state.createForm.questionContent = "Repeat";
    http.post.mockResolvedValue(ok({ ...question(), mastered: null }));
    await state.createQuestion();
    await flush();
    expect(state.questions).toHaveLength(1);
    expect(state.stats.mastered).toBeNull();
    expect(host.querySelector(".btn-mastery").disabled).toBe(true);
    expect(notify.success).toHaveBeenCalledTimes(1);
  });
  it.each([
    { response: { status: 502 } },
    { response: { status: 200, data: { code: 503 } } },
  ])(
    "locks an uncertain write until an authorized list reread: %j",
    async (failure) => {
      const { state } = await mount();
      http.put.mockRejectedValue(failure);
      await state.toggleMastered(state.questions[0]);
      expect(state.uncertainWrites.has("41")).toBe(true);
      await state.toggleMastered(state.questions[0]);
      expect(http.put).toHaveBeenCalledTimes(1);
      http.get.mockRejectedValue({ response: { status: 503 } });
      await state.loadQuestions();
      expect(state.uncertainWrites.has("41")).toBe(true);
      http.get.mockResolvedValue(ok([{ ...question(), mastered: true }]));
      await state.loadQuestions();
      expect(state.uncertainWrites.size).toBe(0);
      expect(state.questions[0].mastered).toBe(true);
    },
  );
  it("preserves and locks create drafts and deletion on a 502 lost response", async () => {
    const { state } = await mount();
    state.createForm.courseId = "7";
    state.createForm.questionContent = "Lost response draft";
    http.post.mockRejectedValue({ response: { status: 502 } });
    await state.createQuestion();
    expect(state.createUncertain).toBe(true);
    expect(state.createForm.questionContent).toBe("Lost response draft");
    await state.createQuestion();
    expect(http.post).toHaveBeenCalledTimes(1);
    http.delete.mockRejectedValue({ response: { status: 502 } });
    await state.deleteQuestion(state.questions[0]);
    expect(state.uncertainWrites.has("41")).toBe(true);
    expect(state.questions).toHaveLength(1);
    await state.deleteQuestion(state.questions[0]);
    expect(http.delete).toHaveBeenCalledTimes(1);
    expect(notify.success).not.toHaveBeenCalled();
  });
  it("never reverses confirmed mastery when resuming review after a lost response", async () => {
    const { state } = await mount();
    await state.startReview();
    http.put.mockRejectedValue({ response: { status: 502 } });
    await state.markMasteredInReview();
    expect(state.reviewMode).toBe(true);
    expect(http.put).toHaveBeenCalledWith("/api/learn/wrong-questions/41", {
      mastered: true,
    });
    http.get.mockResolvedValue(ok([{ ...question(), mastered: true }]));
    await state.loadQuestions();
    expect(state.currentReviewQuestion.mastered).toBe(true);
    await state.markMasteredInReview();
    await flush();
    expect(http.put).toHaveBeenCalledTimes(1);
    expect(state.reviewMode).toBe(false);
  });
  it("reconciles an uncertain cross-course create against the account list without resending", async () => {
    const { state } = await mount();
    state.createForm.courseId = "8";
    state.createForm.questionContent = "Cross-course draft";
    http.post.mockRejectedValue({ response: { status: 502 } });
    await state.createQuestion();
    http.get.mockImplementation((url, config) =>
      Promise.resolve(
        ok(
          config.params.courseId
            ? [question()]
            : [
                {
                  ...question(52, "Cross-course draft"),
                  courseId: 8,
                  userAnswer: null,
                },
              ],
        ),
      ),
    );
    await state.loadQuestions();
    expect(http.get).toHaveBeenCalledWith(
      "/api/learn/wrong-questions",
      expect.objectContaining({ params: {} }),
    );
    expect(state.createUncertain).toBe(false);
    expect(state.createForm.questionContent).toBe("");
    await state.createQuestion();
    expect(http.post).toHaveBeenCalledTimes(1);
  });
  it("requires a successful list confirmation even after an acknowledged mastery write", async () => {
    const { state } = await mount();
    http.put.mockResolvedValue(ok(null));
    http.get.mockRejectedValue({ response: { status: 503 } });
    await state.startReview();
    await state.markMasteredInReview();
    expect(state.reviewMode).toBe(true);
    expect(state.uncertainWrites.has("41")).toBe(true);
  });
  it("ignores delayed mutation feedback after changing accounts", async () => {
    const { state } = await mount();
    const pending = deferred();
    http.put.mockReturnValue(pending.promise);
    const write = state.toggleMastered(state.questions[0]);
    auth.state.accountRevision++;
    await flush();
    pending.resolve(ok(null));
    await write;
    expect(state.questions[0].mastered).toBe(false);
  });
});
