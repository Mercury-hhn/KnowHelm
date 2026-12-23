/* eslint-disable vue/one-component-per-file */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import Analytics from "./Analytics.vue";
import en from "@/locales/en-US.json";

const httpGet = vi.fn();
const pdfExport = vi.fn();
let auth, app, host;
vi.mock("@/api/http", () => ({
  default: { get: (...args) => httpGet(...args) },
}));
vi.mock("@/store/auth", () => ({ useAuthStore: () => auth }));
vi.mock("@/utils/pdfExport", () => ({
  exportStudentReportPdf: (...args) => pdfExport(...args),
}));
vi.mock("@/utils/notify", () => ({
  default: { error: vi.fn(), success: vi.fn(), warning: vi.fn() },
}));
vi.mock("@/components/student/StudentMetricRail.vue", () => ({
  default: {
    props: ["items"],
    template:
      '<div data-metrics><span v-for="item in items" :key="item.label">{{ item.label }}: {{ item.value }}</span></div>',
  },
}));
vi.mock("@/components/student/StudentCourseContext.vue", () => ({
  default: {
    props: ["courseName", "courseHint"],
    template: "<div data-context>{{ courseName }} {{ courseHint }}</div>",
  },
}));
const response = (data) => ({ data: { code: 0, data } });
const flush = async () => {
  for (let i = 0; i < 10; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const deferred = () => {
  let resolve;
  const promise = new Promise((done) => {
    resolve = done;
  });
  return { promise, resolve };
};
const normalGet = (url) => {
  if (url === "/api/stats/my")
    return Promise.resolve(
      response({ enrolled: 2, finished: 3, hours: 1.5, averageProgress: 25 }),
    );
  if (url === "/api/enrollments")
    return Promise.resolve(
      response([
        { id: 1, title: "Course A", progress: null },
        { id: 2, title: "Course B", progress: 0 },
      ]),
    );
  if (url === "/api/stats/trends/weekly")
    return Promise.resolve(
      response({
        dates: ["2026-10-30"],
        personalProgress: [null],
        cohortProgress: [null],
      }),
    );
  if (url === "/api/stats/heatmap")
    return Promise.resolve(response({ data: [] }));
  if (url === "/api/leaderboard/global")
    return Promise.resolve(response({ rankings: [] }));
  if (url === "/api/stats/knowledge-radar")
    return Promise.resolve(response(null));
  throw new Error(`Unexpected ${url}`);
};
const mount = async () => {
  host = document.createElement("div");
  document.body.append(host);
  app = createApp(Analytics);
  app.use(
    createI18n({ legacy: false, locale: "en-US", messages: { "en-US": en } }),
  );
  app.component("RouterLink", { template: "<a><slot /></a>" });
  app.component("ElButton", { template: "<button><slot /></button>" });
  app.component("ElSelect", { template: "<div><slot /></div>" });
  app.component("ElOption", { template: "<span />" });
  app.mount(host);
  await flush();
};
beforeEach(() => {
  auth = reactive({
    profile: { id: 1, username: "first" },
    accountRevision: 0,
    isStudent: true,
  });
  httpGet.mockReset().mockImplementation(normalGet);
  pdfExport.mockReset();
});
afterEach(() => {
  app?.unmount();
  host?.remove();
});
describe("Analytics data and account boundaries", () => {
  it("distinguishes unknown progress and real zero with one percent sign", async () => {
    await mount();
    const rows = [...host.querySelectorAll(".course-queue__item")];
    expect(rows[0].textContent).toContain("Progress unavailable");
    expect(rows[0].textContent).not.toContain("0%");
    expect(rows[1].textContent).toContain("Current progress 0%");
    expect(host.textContent).not.toContain("%%");
    expect(host.querySelector(".analytics-insights").textContent).toContain(
      "Progress unavailable",
    );
  });
  it("shows request failure and unknown metrics without a computed zero", async () => {
    httpGet.mockImplementation((url) =>
      url === "/api/stats/my"
        ? Promise.reject(new Error("offline"))
        : normalGet(url),
    );
    await mount();
    expect(host.querySelector('[role="alert"]').textContent).toContain(
      "Failed to load study analytics",
    );
    expect(host.querySelector("[data-metrics]").textContent).toContain(
      "Study time: --",
    );
  });
  it("ignores the previous account's delayed overview and leaderboard", async () => {
    const old = deferred();
    httpGet.mockImplementation(() => old.promise);
    await mount();
    httpGet.mockImplementation(normalGet);
    auth.profile = { id: 2, username: "second" };
    auth.accountRevision += 1;
    await flush();
    old.resolve(
      response({
        enrolled: 99,
        rankings: [{ rank: 1, username: "PRIVATE FIRST ACCOUNT", value: 99 }],
      }),
    );
    await flush();
    expect(host.textContent).not.toContain("PRIVATE FIRST ACCOUNT");
    expect(host.querySelector("[data-metrics]").textContent).toContain(
      "Enrolled courses: 2",
    );
  });
  it("ignores radar A after switching to course B", async () => {
    const oldRadar = deferred();
    httpGet.mockImplementation((url, options) =>
      url === "/api/stats/knowledge-radar" && options.params.courseId === 1
        ? oldRadar.promise
        : normalGet(url),
    );
    await mount();
    host.querySelectorAll(".course-queue__item")[1].click();
    await flush();
    oldRadar.resolve(
      response({ labels: ["STALE COURSE A"], userData: [80], avgData: [40] }),
    );
    await flush();
    expect(host.textContent).not.toContain("STALE COURSE A");
    expect(host.querySelector("[data-context]").textContent).toContain(
      "Course B",
    );
  });
  it("exports actual fields and unavailable course completion counts", async () => {
    await mount();
    [...host.querySelectorAll("button")]
      .find((button) => button.textContent.includes("Export PDF"))
      .click();
    expect(pdfExport).toHaveBeenCalledWith(
      expect.objectContaining({
        stats: {
          totalCourses: 2,
          completed: "N/A",
          inProgress: "N/A",
          totalMinutes: 90,
          avgProgress: 25,
        },
      }),
    );
  });
  it("keeps real zero radar samples visible and rejects business-error data", async () => {
    httpGet.mockImplementation((url) => {
      if (url === "/api/stats/knowledge-radar")
        return Promise.resolve(
          response({ labels: ["Zero sample"], userData: [0], avgData: [null] }),
        );
      if (url === "/api/stats/my")
        return Promise.resolve({
          data: { code: 403, data: { hours: 99, enrolled: 99 } },
        });
      return normalGet(url);
    });
    await mount();
    expect(host.querySelector(".mastery-list").textContent).toContain(
      "Zero sample",
    );
    expect(host.querySelector(".mastery-list").textContent).toContain("0%");
    expect(host.querySelector("[data-metrics]").textContent).not.toContain(
      "99",
    );
    expect(host.querySelector('[role="alert"]')).not.toBeNull();
  });
});
