import { beforeEach, afterEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import Courses from "./Courses.vue";
import messages from "@/locales/en-US.json";
const state = vi.hoisted(() => ({
  route: null,
  auth: null,
  get: vi.fn(),
  enroll: vi.fn(),
  rerank: vi.fn(),
}));
vi.mock("vue-router", () => ({
  useRoute: () => state.route,
  useRouter: () => ({ push: vi.fn() }),
}));
vi.mock("@/store/auth", () => ({ useAuthStore: () => state.auth }));
vi.mock("@/api/courseApi", () => ({
  fetchCourses: (...a) => state.get(...a),
  fetchEnrolledCourses: (...a) => state.enroll(...a),
}));
vi.mock("@/utils/aiRerank", () => ({
  requestRerank: (...a) => state.rerank(...a),
}));
vi.mock("@/components/CourseCard.vue", () => ({
  default: {
    props: ["course"],
    template:
      '<article class="result">{{course.title}}:{{course.enrolled == null ? "unknown" : course.enrolled}}</article>',
  },
}));
const response = (title, total = 1) => ({
  data: { data: { records: [{ id: 1, title }], total } },
});
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((r, e) => {
    resolve = r;
    reject = e;
  });
  return { promise, resolve, reject };
};
let app, host;
const settle = async () => {
  for (let i = 0; i < 8; i++) await nextTick();
  await new Promise((r) => setTimeout(r, 0));
};
function mount() {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(Courses);
  app.use(
    createI18n({ legacy: false, locale: "en", messages: { en: messages } }),
  );
  app.mount(host);
}
beforeEach(() => {
  state.route = reactive({ query: {}, fullPath: "/courses" });
  state.auth = reactive({
    token: "test",
    accountRevision: 0,
    profile: { id: 1, role: "STUDENT" },
  });
  state.get.mockReset();
  state.enroll.mockReset().mockResolvedValue({ data: { data: [] } });
  state.rerank.mockReset();
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});
describe("course request lifecycle", () => {
  it("rejects the first A response after A-B-A even when transport ignores abort", async () => {
    const a = deferred(),
      b = deferred(),
      again = deferred();
    state.get
      .mockReturnValueOnce(a.promise)
      .mockReturnValueOnce(b.promise)
      .mockReturnValueOnce(again.promise);
    mount();
    await settle();
    state.route.query = { kw: "B" };
    state.route.fullPath = "/courses?kw=B";
    await settle();
    state.route.query = {};
    state.route.fullPath = "/courses";
    await settle();
    again.resolve(response("current A"));
    await settle();
    a.resolve(response("stale A"));
    b.resolve(response("stale B"));
    await settle();
    expect(host.textContent).toContain("current A");
    expect(host.textContent).not.toContain("stale");
    expect(state.get.mock.calls[0][1].signal.aborted).toBe(true);
    expect(state.rerank).not.toHaveBeenCalled();
  });
  it("does not turn enrollment failure into not enrolled", async () => {
    state.get.mockResolvedValue(response("course"));
    state.enroll.mockRejectedValue(new Error("offline"));
    mount();
    await settle();
    expect(host.querySelector(".result").textContent).toContain("unknown");
    expect(host.textContent).toContain("Enrollment status could not be loaded");
  });
  it("clears previous account results and ignores its late response", async () => {
    const old = deferred();
    state.get
      .mockReturnValueOnce(old.promise)
      .mockResolvedValueOnce(response("new account"));
    mount();
    await settle();
    state.auth.profile = { id: 2, role: "STUDENT" };
    await settle();
    old.resolve(response("private old account"));
    await settle();
    expect(host.textContent).toContain("new account");
    expect(host.textContent).not.toContain("private old account");
  });
  it("rejects fake totals when returned collection violates requested page size", async () => {
    state.get.mockResolvedValue({
      data: {
        data: {
          records: Array.from({ length: 25 }, (_, id) => ({
            id,
            title: "course",
          })),
          total: 0,
        },
      },
    });
    mount();
    await settle();
    expect(host.textContent).toContain("Reliable pagination unavailable");
    expect(host.querySelector(".el-pagination")).toBeNull();
  });
});

it("invalidates same-tick A-B-A and a new session of the same principal synchronously", async () => {
  const old = deferred(),
    b = deferred(),
    a = deferred(),
    session = deferred();
  state.get
    .mockReturnValueOnce(old.promise)
    .mockReturnValueOnce(b.promise)
    .mockReturnValueOnce(a.promise)
    .mockReturnValueOnce(session.promise);
  mount();
  state.auth.profile = { id: 2, role: "STUDENT" };
  state.auth.profile = { id: 1, role: "STUDENT" };
  state.auth.accountRevision++;
  expect(state.get).toHaveBeenCalledTimes(4);
  expect(state.get.mock.calls[0][1].signal.aborted).toBe(true);
  session.resolve(response("new session"));
  await settle();
  old.resolve(response("old secret"));
  b.resolve(response("other secret"));
  a.resolve(response("old same account"));
  await settle();
  expect(host.textContent).toContain("new session");
  expect(host.textContent).not.toContain("secret");
  expect(host.textContent).not.toContain("old same account");
});
it("does not turn missing per-user progress into an empty completed collection", async () => {
  state.route.query = { filter: "completed" };
  state.route.fullPath = "/courses?filter=completed";
  state.get.mockResolvedValue(response("real Course response"));
  state.enroll.mockResolvedValue({
    data: { data: [{ id: 1, title: "real Course response" }] },
  });
  mount();
  await settle();
  expect(host.textContent).toContain(
    "Some personal course progress is unavailable",
  );
  expect(host.textContent).not.toContain("No courses yet");
});
it("isolates a rejected old AI operation and its finally after accountRevision changes", async () => {
  const old = deferred();
  state.get.mockResolvedValue({
    data: {
      data: {
        records: [
          { id: 1, title: "first" },
          { id: 2, title: "second" },
        ],
        total: 2,
      },
    },
  });
  const next = deferred();
  state.rerank
    .mockReturnValueOnce(old.promise)
    .mockReturnValueOnce(next.promise);
  mount();
  await settle();
  expect(state.rerank).toHaveBeenCalledTimes(1);
  state.auth.accountRevision++;
  await settle();
  expect(state.rerank).toHaveBeenCalledTimes(2);
  old.resolve({ status: "error" });
  await settle();
  expect(host.textContent).not.toContain("AI ordering failed");
  expect(state.get).toHaveBeenCalledTimes(2);
});

it("late list error cannot replace new-session success or loading state", async () => {
  const old = deferred();
  state.get
    .mockReturnValueOnce(old.promise)
    .mockResolvedValue(response("new current"));
  mount();
  state.auth.accountRevision++;
  await settle();
  old.reject(new Error("old request failed"));
  await settle();
  expect(host.textContent).toContain("new current");
  expect(host.querySelector(".course-state")).toBeNull();
  expect(host.querySelector(".ant-spin-spinning")).toBeNull();
});
it("uses the enrollment view personal progress rather than course-wide statistics", async () => {
  state.route.query = { filter: "ongoing" };
  state.route.fullPath = "/courses?filter=ongoing";
  const records = [
    { id: 1, title: "unstarted" },
    { id: 2, title: "in progress" },
    { id: 3, title: "completed" },
  ];
  state.get.mockResolvedValue({ data: { data: { records, total: 3 } } });
  state.enroll.mockResolvedValue({
    data: {
      data: records.map((item, index) => ({ ...item, progress: index * 50 })),
    },
  });
  mount();
  await settle();
  expect(host.querySelectorAll(".result")).toHaveLength(2);
  expect(host.textContent).not.toContain("completed:true");
  state.route.query = { filter: "completed" };
  state.route.fullPath = "/courses?filter=completed";
  await settle();
  expect(host.querySelectorAll(".result")).toHaveLength(1);
  expect(host.textContent).toContain("completed:true");
});
