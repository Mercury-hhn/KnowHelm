import { afterEach, expect, it, vi } from "vitest";
import { createApp, h, nextTick } from "vue";
import { createMemoryHistory, createRouter } from "vue-router";
import i18n from "@/i18n";
import { ElButton, ElIcon } from "element-plus";
import DashboardStats from "./DashboardStats.vue";
import TodoList from "./TodoList.vue";
import Home from "@/views/Home.vue";

const { dashboard } = vi.hoisted(() => ({
  dashboard: {
    loading: false,
    error: null,
    accountScope: "1:STUDENT",
    hasLoaded: true,
    blockState: Object.fromEntries(
      ["stats", "todos", "chartData", "recentCourses"].map((key) => [
        key,
        { loading: false, error: null, loaded: true, updatedAt: 1 },
      ]),
    ),
    stats: {
      studyHours: 0,
      pendingAssignments: 1,
      courseProgress: null,
      ranking: null,
    },
    todos: [
      { id: 42, type: "assignment", name: "Synthetic work", deadline: null },
    ],
    todayCourses: [],
    recentCourses: [],
    chartData: {},
    loadHome: vi.fn(),
    cancelPending: vi.fn(),
    isStale: () => false,
  },
}));
vi.mock("@/store/dashboard", () => ({ useDashboardStore: () => dashboard }));
vi.mock("./HeroBanner.vue", () => ({ default: { render: () => null } }));
vi.mock("./ProgressChart.vue", () => ({ default: { render: () => null } }));
vi.mock("./RecentCourses.vue", () => ({ default: { render: () => null } }));
let app, host;
afterEach(() => {
  app?.unmount();
  host?.remove();
  vi.clearAllMocks();
});
function mount(component, props = {}, router) {
  host = document.createElement("div");
  app = createApp({ render: () => h(component, props) });
  app.use(i18n);
  app.component("ElButton", ElButton).component("ElIcon", ElIcon);
  if (router) app.use(router);
  app.mount(host);
}
it("displays unavailable metrics distinctly from actual zero", () => {
  mount(DashboardStats, { stats: dashboard.stats });
  const values = [...host.querySelectorAll(".stat-value")].map(
    (el) => el.textContent,
  );
  expect(values).toEqual(["0h", "1", "暂无可靠数据", "暂无可靠数据"]);
});
it("provides a go-to-work action without any completion control", () => {
  const onTodoClick = vi.fn(),
    onComplete = vi.fn();
  mount(TodoList, { todos: dashboard.todos, onTodoClick, onComplete });
  expect(host.querySelector('input[type="checkbox"], el-checkbox')).toBeNull();
  const action = host.querySelector("button.todo-content");
  expect(action.textContent).toContain("去完成");
  action.click();
  expect(onTodoClick).toHaveBeenCalledWith(dashboard.todos[0]);
  expect(onComplete).not.toHaveBeenCalled();
});
it("opens the existing assignment flow with the selected id without changing its pending status", async () => {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: "/", component: Home },
      { path: "/assignments", component: { render: () => null } },
    ],
  });
  await router.push("/");
  mount(Home, {}, router);
  host.querySelector("button.todo-content").click();
  await new Promise((resolve) => setTimeout(resolve, 0));
  await nextTick();
  expect(router.currentRoute.value.fullPath).toBe(
    "/assignments?assignmentId=42",
  );
  expect(dashboard.todos).toHaveLength(1);
  expect(dashboard.stats.pendingAssignments).toBe(1);
});

it("refreshes on each home entry even when the overview cache is fresh", async () => {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: "/", component: Home }],
  });
  await router.push("/");
  mount(Home, {}, router);
  await nextTick();
  expect(dashboard.loadHome).toHaveBeenLastCalledWith(true);
  app.unmount();
  app = null;
  dashboard.loadHome.mockClear();
  mount(Home, {}, router);
  await nextTick();
  expect(dashboard.loadHome).toHaveBeenCalledExactlyOnceWith(true);
});

it("uses server urgency for a deadline that already expired today", () => {
  const now = new Date();
  const today = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
  mount(TodoList, {
    todos: [
      {
        id: 1,
        name: "Expired today",
        deadline: today,
        dueAt: `${today}T00:00:00`,
        urgency: "overdue",
      },
      { id: 2, name: "Due today", deadline: today, urgency: "urgent-today" },
      { id: 3, name: "Due soon", deadline: today, urgency: "urgent-soon" },
    ],
  });
  const items = host.querySelectorAll(".todo-item");
  expect(items[0].classList.contains("urgency-overdue")).toBe(true);
  expect(items[0].querySelector(".todo-deadline").textContent).toBe("已逾期");
  expect(items[0].textContent).not.toContain("今天截止");
  expect(items[1].classList.contains("urgency-today")).toBe(true);
  expect(items[1].querySelector(".todo-deadline").textContent).toBe("今天截止");
  expect(items[2].classList.contains("urgency-soon")).toBe(true);
});

it("does not show empty success or metrics before independent blocks have loaded", async () => {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: "/", component: Home }],
  });
  await router.push("/");
  const previous = dashboard.blockState;
  dashboard.blockState = Object.fromEntries(
    Object.keys(previous).map((key) => [
      key,
      { loading: true, error: null, loaded: false, updatedAt: null },
    ]),
  );
  try {
    mount(Home, {}, router);
    await nextTick();
    expect(host.querySelector(".todo-list")).toBeNull();
    expect(host.querySelector(".stat-value")).toBeNull();
    expect(host.querySelectorAll('[role="status"]')).toHaveLength(4);
  } finally {
    dashboard.blockState = previous;
  }
});
