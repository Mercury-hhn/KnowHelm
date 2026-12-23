import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import Overview from "./TeachOverview.vue";
const mocks = vi.hoisted(() => ({ get: vi.fn(), auth: {} }));
vi.mock("@/api/http", () => ({ default: { get: mocks.get } }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => mocks.auth.state }));
const ok = (data) => ({ data: { code: 0, data } });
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
let app, host;
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(Overview);
  app.use(
    createI18n({
      legacy: false,
      locale: "en",
      messages: {},
      missingWarn: false,
      fallbackWarn: false,
    }),
  );
  app.component("RouterLink", {
    props: ["to"],
    template: '<a :href="to"><slot /></a>',
  });
  app.config.warnHandler = () => {};
  app.mount(host);
  await flush();
};
const normal = (url) =>
  Promise.resolve(
    ok(
      url.includes("/courses/")
        ? [{ id: 10, title: "Current course", enrollCount: null }]
        : url.includes("/submissions/")
          ? [
              {
                id: 1,
                assignmentId: 11,
                assignmentTitle: "Current review",
                studentName: "Student",
                courseName: "Course",
              },
            ]
          : url.includes("/alerts")
            ? { alerts: [] }
            : [],
    ),
  );
beforeEach(() => {
  vi.clearAllMocks();
  mocks.auth.state = reactive({
    token: "test",
    accountRevision: 0,
    profile: { id: 1, role: "TEACHER" },
  });
  mocks.get.mockImplementation(normal);
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});
describe("Teacher overview reliable reads", () => {
  it("clears protected data when the current account loses its teacher role", async () => {
    await mount();
    mocks.get.mockClear();
    mocks.auth.state.profile.role = "STUDENT";
    await flush();
    expect(mocks.get).not.toHaveBeenCalled();
    expect(host.querySelector(".context-card")).toBeNull();
    expect(host.textContent).not.toContain("Current review");
  });
  it("shows loading instead of an empty or steady summary before requests finish", async () => {
    const wait = deferred();
    mocks.get.mockReturnValue(wait.promise);
    await mount();
    expect(host.querySelector("[role=status]")).not.toBeNull();
    expect(host.textContent).not.toContain("steadyTitle");
    expect(host.querySelector(".guided-empty")).toBeNull();
  });
  it("uses owned course list count instead of nonexistent dashboard fields", async () => {
    await mount();
    expect(mocks.get.mock.calls.map(([url]) => url)).not.toContain(
      "/api/stats/teacher/dashboard",
    );
    expect(host.textContent).toContain("Current course");
    expect(host.querySelector(".context-card__link").getAttribute("href")).toBe(
      "/teach/courses/10/sections",
    );
    expect(host.querySelectorAll(".priority-task strong")[2].textContent).toBe(
      "1",
    );
    expect(host.textContent).not.toContain("undefined");
  });
  it("keeps failed and malformed data distinct from an empty list", async () => {
    mocks.get.mockImplementation((url) =>
      url.includes("/courses/")
        ? Promise.resolve(ok(null))
        : Promise.reject({ response: { status: 403 } }),
    );
    await mount();
    expect(host.querySelector("[role=alert]")).not.toBeNull();
    expect(host.querySelectorAll(".guided-empty--error")).toHaveLength(4);
    expect(
      host.querySelector(".guided-empty--error").textContent,
    ).not.toContain("emptyTitle");
    expect(host.textContent).not.toContain("steadyTitle");
  });
  it("recovers from explicit retry without sending any writes", async () => {
    mocks.get.mockRejectedValue(new Error("offline"));
    await mount();
    mocks.get.mockImplementation(normal);
    host.querySelector(".hero-alert__action").click();
    await flush();
    expect(host.querySelector(".context-card")).not.toBeNull();
    expect(host.querySelector(".hero-alert")).toBeNull();
  });
  it("clears the prior account and ignores its delayed responses", async () => {
    const wait = deferred();
    mocks.get.mockReturnValue(wait.promise);
    await mount();
    mocks.get.mockImplementation((url) =>
      Promise.resolve(ok(url.includes("/alerts") ? { alerts: [] } : [])),
    );
    mocks.auth.state.profile = { id: 2, role: "TEACHER" };
    await flush();
    wait.resolve(ok([{ id: 10, title: "Private old course" }]));
    await flush();
    expect(host.textContent).not.toContain("Private old course");
    expect(host.querySelector(".context-card")).toBeNull();
  });
  it("does not request protected data after logout", async () => {
    await mount();
    mocks.get.mockClear();
    mocks.auth.state.token = "";
    await flush();
    expect(mocks.get).not.toHaveBeenCalled();
    expect(host.textContent).not.toContain("Current course");
  });
});
