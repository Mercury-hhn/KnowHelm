import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createPinia, disposePinia, setActivePinia } from "pinia";
import { useAuthStore } from "./auth";
import { useDashboardStore } from "./dashboard";
import {
  fetchDashboardOverview,
  fetchTodoList,
  fetchLearningStats,
  fetchProgressChartData,
  fetchRecentCourses,
} from "@/api/dashboard";

vi.mock("@/api/authApi", () => ({ logout: vi.fn(), refreshToken: vi.fn() }));

vi.mock("@/api/dashboard", () => ({
  fetchDashboardOverview: vi.fn(),
  fetchLearningStats: vi.fn(),
  fetchTodaySchedule: vi.fn(),
  fetchTodoList: vi.fn(),
  fetchProgressChartData: vi.fn(),
  fetchRecentCourses: vi.fn(),
}));

describe("dashboard account scoping", () => {
  let pinia;
  beforeEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    pinia = createPinia();
    setActivePinia(pinia);
    vi.clearAllMocks();
    vi.resetAllMocks();
  });
  afterEach(() => disposePinia(pinia));

  function signIn(id) {
    useAuthStore().applySession({
      accessToken: `account-${id}`,
      profile: { id, role: "STUDENT" },
    });
  }

  function overview(hours) {
    return {
      data: {
        data: {
          stats: { studyHours: hours },
          todos: [],
          todayCourses: [],
          recentCourses: [],
          chartData: { weeklyStudyHours: [], courseCompletion: [] },
        },
      },
    };
  }

  function deferred() {
    let resolve, reject;
    const promise = new Promise((yes, no) => {
      resolve = yes;
      reject = no;
    });
    return { promise, resolve, reject };
  }

  it("does not reuse a previous account's cached overview", async () => {
    const auth = useAuthStore();
    auth.applySession({
      accessToken: "account-a",
      profile: { id: 1, role: "STUDENT" },
    });

    fetchDashboardOverview
      .mockResolvedValueOnce(overview(1))
      .mockResolvedValueOnce(overview(8));

    const dashboard = useDashboardStore();
    await dashboard.loadOverview();
    expect(dashboard.stats.studyHours).toBe(1);

    auth.applySession({
      accessToken: "account-b",
      profile: { id: 2, role: "STUDENT" },
    });
    await dashboard.loadOverview();

    expect(fetchDashboardOverview).toHaveBeenCalledTimes(2);
    expect(dashboard.stats.studyHours).toBe(8);
  });

  it("clears synchronously on logout and refuses anonymous reads and writes", async () => {
    signIn(1);
    fetchDashboardOverview.mockResolvedValueOnce(overview(3));
    const dashboard = useDashboardStore();
    await dashboard.loadOverview();
    const logout = useAuthStore().logout();
    expect(dashboard.hasLoaded).toBe(false);
    expect(dashboard.stats.studyHours).toBeNull();
    expect(dashboard.todos).toEqual([]);
    expect(await dashboard.loadOverview()).toBe(false);
    expect(await dashboard.loadTodos()).toBe(false);
    expect(dashboard.completeTodo).toBeUndefined();
    expect(fetchDashboardOverview).toHaveBeenCalledTimes(1);
    expect(fetchTodoList).not.toHaveBeenCalled();
    await logout;
  });

  it("ignores an old account's late overview and child error without refreshing the new account", async () => {
    signIn(1);
    const oldOverview = deferred(),
      oldTodos = deferred(),
      current = deferred();
    fetchDashboardOverview
      .mockReturnValueOnce(oldOverview.promise)
      .mockReturnValueOnce(current.promise);
    fetchTodoList.mockReturnValueOnce(oldTodos.promise);
    const dashboard = useDashboardStore();
    const first = dashboard.loadOverview();
    const child = dashboard.loadTodos();
    const oldSignal = fetchDashboardOverview.mock.calls[0][0].signal;
    signIn(2);
    expect(oldSignal.aborted).toBe(true);
    const next = dashboard.loadOverview();
    oldOverview.resolve(overview(90));
    oldTodos.reject(new Error("old account unavailable"));
    expect(await Promise.all([first, child])).toEqual([false, false]);
    expect(dashboard.loading).toBe(true);
    expect(dashboard.error).toBeNull();
    expect(dashboard.stats.studyHours).toBeNull();
    expect(fetchDashboardOverview).toHaveBeenCalledTimes(2);
    current.resolve(overview(8));
    await next;
    expect(dashboard.stats.studyHours).toBe(8);
    expect(dashboard.loading).toBe(false);
  });

  it("keeps the newest refresh, rejects incomplete data and recovers without losing prior data", async () => {
    signIn(1);
    const old = deferred();
    fetchDashboardOverview
      .mockReturnValueOnce(old.promise)
      .mockResolvedValueOnce(overview(8));
    const dashboard = useDashboardStore();
    const first = dashboard.loadOverview();
    await dashboard.refresh();
    old.reject(new Error("late failure"));
    expect(await first).toBe(false);
    expect(dashboard.stats.studyHours).toBe(8);
    expect(dashboard.error).toBeNull();
    const invalidChart = overview(100);
    invalidChart.data.data.chartData.weeklyStudyHours = [null];
    for (const invalid of [{ data: { data: {} } }, invalidChart]) {
      fetchDashboardOverview.mockResolvedValueOnce(invalid);
      await expect(dashboard.refresh()).rejects.toThrow();
    }
    expect(dashboard.hasLoaded).toBe(true);
    expect(dashboard.stats.studyHours).toBe(8);
    expect(dashboard.error).toBeTruthy();
    fetchDashboardOverview.mockResolvedValueOnce(overview(9));
    await dashboard.refresh();
    expect(dashboard.stats.studyHours).toBe(9);
    expect(dashboard.error).toBeNull();
  });

  it("keeps prior data on refresh failure and cancels on page disposal", async () => {
    signIn(1);
    const dashboard = useDashboardStore();
    fetchDashboardOverview.mockResolvedValueOnce(overview(3));
    await dashboard.loadOverview();
    fetchDashboardOverview.mockRejectedValueOnce(new Error("offline"));
    await expect(dashboard.refresh()).rejects.toThrow("offline");
    expect(dashboard.hasLoaded).toBe(true);
    expect(dashboard.error).toBeTruthy();
    const pending = deferred();
    fetchDashboardOverview.mockReturnValueOnce(pending.promise);
    const request = dashboard.refresh();
    const signal = fetchDashboardOverview.mock.calls.at(-1)[0].signal;
    dashboard.cancelPending();
    pending.resolve(overview(99));
    expect(await request).toBe(false);
    expect(signal.aborted).toBe(true);
    expect(dashboard.stats.studyHours).toBe(3);
    expect(dashboard.loading).toBe(false);
  });
  it("clears cached data on permission rejection and keeps unknown values distinct from zero", async () => {
    signIn(1);
    const response = overview(0);
    response.data.data.stats.courseProgress = null;
    fetchDashboardOverview.mockResolvedValueOnce(response);
    const dashboard = useDashboardStore();
    await dashboard.loadOverview();
    expect(dashboard.stats.studyHours).toBe(0);
    expect(dashboard.stats.courseProgress).toBeNull();
    const forbidden = Object.assign(new Error("forbidden"), {
      response: { status: 403 },
    });
    fetchDashboardOverview.mockRejectedValueOnce(forbidden);
    await expect(dashboard.refresh()).rejects.toThrow("forbidden");
    expect(dashboard.hasLoaded).toBe(false);
    expect(dashboard.stats.studyHours).toBeNull();
    expect(dashboard.error).toContain("无权");
  });
  it("clears all cached blocks when a child request is forbidden", async () => {
    signIn(1);
    fetchDashboardOverview.mockResolvedValueOnce(overview(3));
    const dashboard = useDashboardStore();
    await dashboard.loadOverview();
    fetchTodoList.mockRejectedValueOnce(
      Object.assign(new Error("forbidden"), { response: { status: 403 } }),
    );
    await expect(dashboard.loadTodos()).rejects.toThrow("forbidden");
    expect(dashboard.hasLoaded).toBe(false);
    expect(dashboard.stats.studyHours).toBeNull();
    expect(dashboard.todos).toEqual([]);
    expect(dashboard.error).toContain("无权");
  });
  it("includes today's date-only deadline in urgent todos using local midnight", () => {
    signIn(1);
    const dashboard = useDashboardStore();
    const now = new Date();
    const dateOnly = (date) =>
      `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
    const tomorrow = new Date(
      now.getFullYear(),
      now.getMonth(),
      now.getDate() + 1,
    );
    dashboard.todos = [
      { id: 1, deadline: dateOnly(now) },
      { id: 2, deadline: dateOnly(tomorrow) },
      { id: 3, deadline: null },
    ];
    expect(dashboard.urgentTodos.map((todo) => todo.id)).toEqual([1]);
  });
});

it("loads independent home blocks, retains stale data on retry failure and clears on forbidden", async () => {
  const pinia = createPinia();
  setActivePinia(pinia);
  useAuthStore().applySession({
    accessToken: "test",
    profile: { id: 8, role: "STUDENT" },
  });
  const store = useDashboardStore();
  fetchLearningStats.mockResolvedValue({ data: { data: { studyHours: 0 } } });
  fetchTodoList.mockRejectedValue(new Error("offline"));
  fetchProgressChartData.mockResolvedValue({
    data: { data: { weeklyStudyHours: [], courseCompletion: [] } },
  });
  fetchRecentCourses.mockResolvedValue({ data: { data: [] } });
  expect(await store.loadHome(true)).toBe(false);
  expect(store.stats.studyHours).toBe(0);
  expect(store.blockState.stats.loaded).toBe(true);
  expect(store.blockState.todos.loaded).toBe(false);
  expect(store.blockState.todos.error).toBeTruthy();
  fetchTodoList.mockResolvedValue({ data: { data: [{ id: 42 }] } });
  await store.loadTodos();
  fetchTodoList.mockRejectedValue(new Error("offline"));
  await expect(store.loadTodos()).rejects.toThrow();
  expect(store.todos).toEqual([{ id: 42 }]);
  expect(store.blockState.todos.loaded).toBe(true);
  expect(store.blockState.todos.error).toBeTruthy();
  fetchTodoList.mockRejectedValue(
    Object.assign(new Error("forbidden"), { response: { status: 403 } }),
  );
  await expect(store.loadTodos()).rejects.toThrow();
  expect(store.stats.studyHours).toBeNull();
  expect(store.todos).toEqual([]);
  expect(store.blockState.stats.loaded).toBe(false);
  disposePinia(pinia);
});

it("ignores all late home blocks across A-B-A and route disposal", async () => {
  const pinia = createPinia();
  setActivePinia(pinia);
  const auth = useAuthStore();
  const sign = (id) =>
    auth.applySession({
      accessToken: "fixture",
      profile: { id, role: "STUDENT" },
    });
  sign(1);
  const store = useDashboardStore();
  let resolve;
  const pending = new Promise((done) => (resolve = done));
  fetchLearningStats.mockReturnValue(pending);
  fetchTodoList.mockResolvedValue({ data: { data: [] } });
  fetchProgressChartData.mockResolvedValue({
    data: { data: { weeklyStudyHours: [], courseCompletion: [] } },
  });
  fetchRecentCourses.mockResolvedValue({ data: { data: [] } });
  const first = store.loadHome(true);
  sign(2);
  sign(1);
  fetchLearningStats.mockResolvedValue({ data: { data: { studyHours: 4 } } });
  await store.loadHome(true);
  resolve({ data: { data: { studyHours: 99 } } });
  expect(await first).toBe(false);
  expect(store.stats.studyHours).toBe(4);
  expect(store.loading).toBe(false);
  let finish;
  fetchLearningStats.mockReturnValue(new Promise((done) => (finish = done)));
  const last = store.loadHome(true);
  store.cancelPending();
  finish({ data: { data: { studyHours: 100 } } });
  expect(await last).toBe(false);
  expect(store.stats.studyHours).toBe(4);
  expect(store.blockState.stats.loading).toBe(false);
  disposePinia(pinia);
});
