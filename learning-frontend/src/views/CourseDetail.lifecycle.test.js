import { beforeEach, afterEach, it, expect, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import CourseDetail from "./CourseDetail.vue";
import en from "@/locales/en-US.json";
const state = vi.hoisted(() => ({
  auth: null,
  route: null,
  get: vi.fn(),
  post: vi.fn(),
  success: vi.fn(),
  warning: vi.fn(),
  error: vi.fn(),
}));
vi.mock("vue-router", () => ({
  useRoute: () => state.route,
  useRouter: () => ({ push: vi.fn() }),
  onBeforeRouteLeave: vi.fn(),
  onBeforeRouteUpdate: vi.fn(),
}));
vi.mock("@/store/auth", () => ({ useAuthStore: () => state.auth }));
vi.mock("@/api/http", () => ({
  default: {
    get: (...args) => state.get(...args),
    post: (...args) => state.post(...args),
  },
}));
vi.mock("@/utils/notify", () => ({
  default: {
    success: (...a) => state.success(...a),
    warning: (...a) => state.warning(...a),
    error: (...a) => state.error(...a),
  },
  confirmAction: vi.fn(),
}));
vi.mock("@/components/KnowledgeGraph.vue", () => ({
  default: { template: "<div />" },
}));
vi.mock("@/components/GuidedLearningPanel.vue", () => ({
  default: { template: "<div />" },
}));
const ok = (data) => ({ data: { data } }),
  detail = (title) =>
    ok({
      course: { id: 1, title, status: 1, enrollCount: 2 },
      sections: [{ id: 10, title: "Section", resources: [] }],
      unassignedResources: [],
    });
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { resolve, reject, promise };
};
let app, host;
const settle = async () => {
  for (let i = 0; i < 8; i++) await nextTick();
  await new Promise((r) => setTimeout(r, 0));
};
const mount = () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(CourseDetail);
  app.component("RouterLink", {
    props: { to: { type: [String, Object], default: null } },
    template: "<a><slot /></a>",
  });
  app.use(createI18n({ legacy: false, locale: "en", messages: { en } }));
  app.mount(host);
};
beforeEach(() => {
  state.auth = reactive({
    token: "test",
    profile: { id: 1, role: "STUDENT" },
    accountRevision: 0,
    isStudent: true,
    hasRole: (role) => role === "STUDENT",
  });
  state.route = reactive({ params: { id: "1" }, query: {} });
  state.get
    .mockReset()
    .mockImplementation((url) =>
      Promise.resolve(
        url === "/courses/1"
          ? detail("current course")
          : url.includes("/status")
            ? ok({ enrolled: false })
            : url.endsWith("/comments")
              ? ok({ items: [], total: 0 })
              : ok([]),
      ),
    );
  state.post.mockReset();
  state.success.mockReset();
  state.error.mockReset();
  state.warning.mockReset();
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});
it("same-principal accountRevision invalidates a late protected detail read synchronously", async () => {
  const old = deferred();
  state.get.mockImplementationOnce(() => old.promise);
  mount();
  state.auth.accountRevision++;
  await settle();
  expect(host.textContent).toContain("current course");
  old.resolve(detail("old secret"));
  await settle();
  expect(host.textContent).not.toContain("old secret");
  expect(state.error).not.toHaveBeenCalled();
});
for (const outcome of ["resolve", "reject"])
  it(`old enrollment ${outcome} cannot publish toast or finally into new same-principal session`, async () => {
    const write = deferred();
    state.post.mockReturnValue(write.promise);
    mount();
    await settle();
    const button = [...host.querySelectorAll("button")].find((el) =>
      el.classList.contains("join-course-btn"),
    );
    expect(button).toBeTruthy();
    button.click();
    await settle();
    state.auth.accountRevision++;
    await settle();
    if (outcome === "resolve") write.resolve(ok({}));
    else write.reject(new Error("old session"));
    await settle();
    expect(state.success).not.toHaveBeenCalled();
    expect(state.warning).not.toHaveBeenCalled();
    expect(state.error).not.toHaveBeenCalled();
    expect(
      [...host.querySelectorAll("button")].find((el) =>
        el.classList.contains("join-course-btn"),
      ).disabled,
    ).toBe(false);
  });

for (const writeOutcome of ["unknown", "failed", "success"])
  for (const statusOutcome of ["false", "failed", "true", "pending"])
    it(`fix2 ${writeOutcome} enrollment with ${statusOutcome} status and detail 500 uses truthful confirmation`, async () => {
      mount();
      await settle();
      const originalGet = state.get.getMockImplementation();
      state.get.mockImplementation((url) => {
        if (url === "/courses/1")
          return Promise.reject({ response: { status: 500 } });
        if (url.includes("/status"))
          return statusOutcome === "pending"
            ? new Promise(() => {})
            : statusOutcome === "failed"
              ? Promise.reject(new Error("status unavailable"))
              : Promise.resolve(ok({ enrolled: statusOutcome === "true" }));
        return originalGet(url);
      });
      if (writeOutcome === "success") state.post.mockResolvedValue(ok({}));
      else
        state.post.mockRejectedValue(
          writeOutcome === "unknown"
            ? new Error("timeout")
            : { response: { status: 500 } },
        );
      host.querySelector(".join-course-btn").click();
      await settle();
      expect(host.textContent).toContain(
        writeOutcome === "success" || statusOutcome === "true"
          ? en.courseDetailPage.workspace.syncFailed
          : en.courseDetailPage.workspace.syncUnknown,
      );
      expect(state.success).not.toHaveBeenCalled();
    });
