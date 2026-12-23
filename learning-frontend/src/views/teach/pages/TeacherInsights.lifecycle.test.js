import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, nextTick, reactive } from "vue";
import { createI18n } from "vue-i18n";
import ElementPlus from "element-plus";
import Activity from "./TeachActivityLogPage.vue";
import Analytics from "./TeachAnalyticsDashboard.vue";
const mocks = vi.hoisted(() => ({
  http: { get: vi.fn() },
  auth: {},
  push: vi.fn(),
  notify: { warning: vi.fn(), error: vi.fn(), success: vi.fn() },
  pdf: vi.fn(),
  charts: [],
}));
vi.mock("@/api/http", () => ({ default: mocks.http }));
vi.mock("@/store/auth", () => ({ useAuthStore: () => mocks.auth.state }));
vi.mock("vue-router", () => ({ useRouter: () => ({ push: mocks.push }) }));
vi.mock("@/utils/notify", () => ({ default: mocks.notify }));
vi.mock("@/utils/pdfExport", () => ({ exportCourseReportPdf: mocks.pdf }));
vi.mock("@/utils/echarts", () => ({
  default: {
    init: (element) => {
      const chart = {
        setOption: vi.fn(),
        dispose: vi.fn(),
        clear: vi.fn(),
        resize: vi.fn(),
        getOption: () => ({}),
        getDom: () => element,
      };
      mocks.charts.push(chart);
      return chart;
    },
  },
}));
const ok = (data) => ({ data: { code: 0, data } });
const defer = () => {
  let resolve, reject;
  const promise = new Promise((a, b) => {
    resolve = a;
    reject = b;
  });
  return { promise, resolve, reject };
};
const apps = [];
const flush = async () => {
  for (let i = 0; i < 25; i++) {
    await Promise.resolve();
    await nextTick();
  }
};
const report = (students = 0) => ({
  summary: {
    totalCourses: 0,
    activeCourses: 0,
    totalStudents: students,
    riskStudents: 0,
    assignmentCompletionRate: 0,
  },
  courses: [],
  classes: [],
  riskStudents: [],
});
const response = (url) =>
  url.includes("/courses/teaching")
    ? [
        { id: 1, title: "Course A" },
        { id: 2, title: "Course B" },
      ]
    : url.includes("/classes/teaching")
      ? [{ id: 7, name: "Class A" }]
      : url.endsWith("/report")
        ? report()
        : url.endsWith("/trends")
          ? {
              dates: ["2026-10-31"],
              submissions: [0],
              graded: [0],
              activities: [0],
            }
          : url.endsWith("/copilot")
            ? { items: [] }
            : url.endsWith("/innovation-evaluation")
              ? { summary: {} }
              : url.includes("activity/logs")
                ? { records: [], total: 0 }
                : [];
async function mount(component) {
  const host = document.createElement("div");
  document.body.append(host);
  const app = createApp(component);
  app.use(ElementPlus);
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
  const vm = app.mount(host);
  apps.push(app);
  await flush();
  return { host, state: vm.$.setupState };
}
beforeEach(() => {
  vi.clearAllMocks();
  mocks.charts = [];
  mocks.auth.state = reactive({
    isAuthenticated: true,
    accountRevision: 0,
    profile: { id: 9, role: "TEACHER" },
  });
  mocks.http.get.mockImplementation((url) =>
    Promise.resolve(ok(response(url))),
  );
  window.matchMedia = vi.fn(() => ({
    matches: true,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  }));
});
afterEach(() => {
  apps.splice(0).forEach((app) => app.unmount());
  document.body.innerHTML = "";
});
describe("teacher activity scoped lifecycle", () => {
  it("never requests an unscoped all/type-only query", async () => {
    const { state } = await mount(Activity);
    expect(
      mocks.http.get.mock.calls.some(([url]) => url.includes("activity/logs")),
    ).toBe(false);
    state.filters.type = "SYSTEM";
    await state.loadLogs();
    await state.loadAllLogs();
    expect(
      mocks.http.get.mock.calls.some(([url]) => url.includes("activity/logs")),
    ).toBe(false);
  });
  it("discards old course results and reset invalidates pending requests", async () => {
    const { state } = await mount(Activity);
    const old = defer();
    mocks.http.get
      .mockReturnValueOnce(old.promise)
      .mockResolvedValue(
        ok({ records: [{ id: 2, title: "Current B" }], total: 1 }),
      );
    state.filters.courseId = 1;
    const pending = state.loadLogs();
    state.filters.courseId = 2;
    await state.refreshLogs();
    await flush();
    old.resolve(ok({ records: [{ id: 1, title: "Old A" }], total: 1 }));
    await pending;
    expect(state.logs[0].id).toBe(2);
    const late = defer();
    mocks.http.get.mockReturnValueOnce(late.promise);
    const p = state.loadLogs();
    state.resetFilters();
    late.resolve(ok({ records: [{ id: 3 }], total: 1 }));
    await p;
    expect(state.logs).toEqual([]);
  });
  it("uses local wall-clock dates and a real zero only after a successful query", async () => {
    const { state } = await mount(Activity);
    state.filters.courseId = 1;
    state.dateRange = ["2026-10-31", "2026-10-31"];
    state.handleDateRangeChange();
    await flush();
    const [, config] = mocks.http.get.mock.calls.find(([url]) =>
      url.includes("activity/logs"),
    );
    expect(config.params.start).toBe("2026-10-31T00:00:00.000");
    expect(config.params.end).toBe("2026-10-31T23:59:59.999");
    expect(state.total).toBe(0);
    mocks.http.get.mockRejectedValueOnce({ response: { status: 403 } });
    await state.loadLogs();
    expect(state.total).toBeNull();
    expect(state.loadError).toBe(true);
  });
  it("clears account data and cannot open a course absent from the authorized options", async () => {
    const { state } = await mount(Activity);
    state.openCourse(99);
    expect(mocks.push).not.toHaveBeenCalled();
    state.openCourse(1);
    expect(mocks.push).toHaveBeenCalledWith("/teach/courses/1/sections");
    const old = defer();
    mocks.http.get.mockReturnValueOnce(old.promise);
    state.filters.courseId = 1;
    const pending = state.loadLogs();
    mocks.auth.state.isAuthenticated = false;
    await flush();
    old.resolve(ok({ records: [{ id: 1, title: "Private old" }], total: 1 }));
    await pending;
    expect(state.logs).toEqual([]);
    expect(state.classList).toEqual([]);
    expect(state.courseList).toEqual([]);
  });
});
describe("teacher analytics source and object lifecycle", () => {
  it("distinguishes calculated zero from missing denominators and keeps seven inclusive calendar days", async () => {
    const { state } = await mount(Analytics);
    expect(state.stats.totalStudents).toBe(0);
    expect(state.stats.activeRate).toBeNull();
    expect(state.stats.completionRate).toBeNull();
    expect(state.formatPercent(null)).toBe("—");
    expect(state.formatPercent(0)).toBe("0%");
    expect(state.sourceKnown.report).toBe(true);
    const range = state.resolveRange();
    expect((new Date(range.end) - new Date(range.start)) / 86400000).toBe(6);
    expect(state.normalizeTrendSeries([0, null], 3)).toEqual([0, null, null]);
    await state.exportPdf();
    expect(mocks.pdf).not.toHaveBeenCalled();
  });
  it("does not invent individual scores, study duration or progress from class aggregates", async () => {
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.endsWith("/report")
            ? {
                ...report(),
                classes: [
                  {
                    classId: 7,
                    className: "Class A",
                    completionRate: 50,
                    activities: 9,
                  },
                ],
                alertSettings: { completionThreshold: 0 },
                riskStudents: [
                  {
                    userId: 5,
                    nickname: "Risk student",
                    riskFlags: "Inactive",
                  },
                ],
              }
            : response(url),
        ),
      ),
    );
    const { state } = await mount(Analytics);
    expect(state.studentDetails[0]).toMatchObject({
      progress: null,
      averageScore: null,
      studyHours: "—",
      submissionRate: 50,
      risk: false,
    });
    expect(state.riskRows[0].name).toBe("Risk student");
    expect(state.stableRows).toEqual([]);
  });
  it("all endpoint failures are a real failure and partial failure keeps unavailable sources unknown", async () => {
    mocks.http.get.mockRejectedValue({ response: { status: 503 } });
    const { state } = await mount(Analytics);
    expect(state.dashboardError).toBe(true);
    expect(state.stats.totalStudents).toBeNull();
    mocks.http.get.mockImplementation((url) =>
      url.endsWith("/report")
        ? Promise.reject({ response: { status: 403 } })
        : Promise.resolve(ok(response(url))),
    );
    await state.loadDashboard();
    expect(state.dashboardError).toBe(false);
    expect(state.dashboardPartialFailure).toBe(true);
    expect(state.stats.totalStudents).toBeNull();
    expect(state.exportReady).toBe(false);
  });
  it("ignores stale report ranges and account responses", async () => {
    const { state } = await mount(Analytics);
    const old = defer();
    mocks.http.get.mockImplementation((url) =>
      url.endsWith("/report")
        ? old.promise
        : Promise.resolve(ok(response(url))),
    );
    const a = state.setPeriod("30d");
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(ok(url.endsWith("/report") ? report(22) : response(url))),
    );
    await state.setPeriod("90d");
    old.resolve(ok(report(11)));
    await a;
    expect(state.stats.totalStudents).toBe(22);
    const late = defer();
    mocks.http.get.mockImplementation(() => late.promise);
    const pending = state.loadDashboard();
    mocks.auth.state.isAuthenticated = false;
    late.resolve(ok(report(99)));
    await pending;
    await flush();
    expect(state.studentDetails).toEqual([]);
    expect(state.stats).toEqual({});
    expect(state.sourceKnown.report).toBe(false);
  });
  it("captures extension IDs, ignores replaced input and exposes null funnel rates without zero coercion", async () => {
    const { state } = await mount(Analytics);
    state.funnelCourseId = 1;
    const old = defer();
    mocks.http.get.mockReturnValueOnce(old.promise);
    const pending = state.loadFunnel();
    await flush();
    state.funnelCourseId = 2;
    old.resolve(
      ok([{ sectionTitle: "Old", completed: 0, total: 0, rate: null }]),
    );
    await pending;
    expect(state.funnelData).toBeNull();
    mocks.http.get.mockResolvedValueOnce(
      ok([{ sectionTitle: "Current", completed: 0, total: 0, rate: null }]),
    );
    await state.loadFunnel();
    expect(
      state.dataTables.find((table) => table.key === "funnel").rows[0],
    ).toEqual(["Current", 0, 0, "—"]);
    expect(mocks.http.get.mock.calls.at(-1)[1].params.courseId).toBe(2);
  });
  it("renders zero-filled trend rows as accessible data and clears denied extension data", async () => {
    const { state, host } = await mount(Analytics);
    expect(
      state.dataTables.find((table) => table.key === "trends").rows[0],
    ).toEqual(["2026-10-31", 0, 0, 0]);
    expect(host.querySelector(".data-tables table")).not.toBeNull();
    state.timelineStudentId = 5;
    mocks.http.get.mockResolvedValueOnce(
      ok([{ date: "2026-10-31", minutes: 0 }]),
    );
    await state.loadTimeline();
    expect(state.timelineData[0].minutes).toBe(0);
    mocks.http.get.mockRejectedValueOnce({ response: { status: 403 } });
    await state.loadTimeline();
    expect(state.timelineError).toBe(true);
    expect(state.timelineData).toBeNull();
  });
  it("recreates chart instances after a failure removes their original DOM", async () => {
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.endsWith("/trends")
            ? {
                dates: ["2026-10-31"],
                submissions: [1],
                graded: [0],
                activities: [0],
              }
            : response(url),
        ),
      ),
    );
    const { state } = await mount(Analytics);
    const old = [...mocks.charts];
    mocks.http.get.mockRejectedValue({ response: { status: 503 } });
    await state.loadDashboard();
    await flush();
    expect(state.dashboardError).toBe(true);
    mocks.http.get.mockImplementation((url) =>
      Promise.resolve(
        ok(
          url.endsWith("/trends")
            ? {
                dates: ["2026-10-31"],
                submissions: [1],
                graded: [0],
                activities: [0],
              }
            : response(url),
        ),
      ),
    );
    await state.loadDashboard();
    await flush();
    expect(state.dashboardError).toBe(false);
    expect(old.some((chart) => chart.dispose.mock.calls.length > 0)).toBe(true);
    expect(mocks.charts.length).toBeGreaterThan(old.length);
  });
  it("clears sensitive data immediately after the teacher role is revoked", async () => {
    const { state } = await mount(Analytics);
    mocks.auth.state.profile.role = "STUDENT";
    await flush();
    expect(state.stats).toEqual({});
    expect(state.sourceKnown.report).toBe(false);
    expect(state.exportReady).toBe(false);
  });
  it.each([403, 500])(
    "rejects HTTP 200 JSON business %s instead of downloading CSV",
    async (code) => {
      const { state } = await mount(Analytics);
      const create = vi.fn();
      const original = URL.createObjectURL;
      URL.createObjectURL = create;
      try {
        mocks.http.get.mockResolvedValueOnce({
          status: 200,
          data: new Blob(
            [JSON.stringify({ code, msg: "Synthetic denied", data: null })],
            { type: "application/json" },
          ),
          headers: { "content-type": "application/json" },
        });
        await state.exportExcel();
        expect(create).not.toHaveBeenCalled();
        expect(mocks.notify.error).toHaveBeenCalledWith("Synthetic denied");
        expect(state.exporting).toBe(false);
      } finally {
        URL.createObjectURL = original;
      }
    },
  );
  it("distinguishes unknown panel sources from confirmed empty lists", async () => {
    const { state, host } = await mount(Analytics);
    state.sourceKnown = {
      ...state.sourceKnown,
      report: false,
      sections: false,
      copilot: false,
    };
    await flush();
    for (const selector of [
      ".panel-card--risk",
      ".panel-card--sections",
      ".panel-card--copilot",
    ]) {
      const panel = host.querySelector(selector);
      expect(panel?.textContent).toContain(
        "teachAnalyticsDashboard.contract.unavailable",
      );
      expect(panel?.textContent).not.toMatch(
        /roster\.risk\.empty|roster\.sections\.empty|copilot\.empty/,
      );
    }
  });
});
