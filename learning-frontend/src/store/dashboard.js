/**
 * Dashboard Store - 仪表板数据状态管理
 * Created: 2026-10-08
 */
import { defineStore } from "pinia";
import { ref, computed, watch, onScopeDispose } from "vue";
import { useAuthStore } from "@/store/auth";
import { translate as t } from "@/i18n";
import {
  fetchDashboardOverview,
  fetchLearningStats,
  fetchTodaySchedule,
  fetchTodoList,
  fetchProgressChartData,
  fetchRecentCourses,
} from "@/api/dashboard";

export const useDashboardStore = defineStore("dashboard", () => {
  const authStore = useAuthStore();
  // ==================== 状态 ====================
  const loading = ref(false);
  const error = ref(null);
  const lastUpdate = ref(null);
  const hasLoaded = ref(false);
  const accountScope = computed(() => {
    const id = authStore.profile?.id ?? authStore.profile?.userId;
    return authStore.token && id != null
      ? `${id}:${authStore.profile?.role || ""}`
      : "";
  });
  let scopeRevision = 0;
  const requests = new Map();
  const fieldVersions = new Map();

  // 统计数据
  const stats = ref({
    studyHours: null,
    studyHoursChange: null, // vs上周百分比变化
    pendingAssignments: null,
    urgentDeadline: null, // 最近截止时间
    courseProgress: null,
    ranking: null,
    rankingChange: null, // vs上月排名变化
  });

  // 今日课程
  const todayCourses = ref([]);

  // 待办事项
  const todos = ref([]);

  // 图表数据
  const chartData = ref({
    weeklyStudyHours: [], // [{ date, hours }, ...]
    courseCompletion: [], // [{ name, value }, ...]
  });

  // 最近课程
  const recentCourses = ref([]);

  // ==================== 计算属性 ====================

  /**
   * 是否需要刷新数据（超过5分钟）
   */
  function isStale() {
    if (!lastUpdate.value) return true;
    const now = Date.now();
    const elapsed = now - lastUpdate.value;
    return elapsed > 5 * 60 * 1000; // 5分钟
  }

  const needsRefresh = computed(isStale);

  /**
   * 紧急待办事项（今天或已过期）
   */
  const urgentTodos = computed(() => {
    const now = new Date();
    const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    return todos.value.filter((todo) => {
      if (!todo.deadline) return false;
      const deadline = new Date(`${todo.deadline.slice(0, 10)}T00:00:00`);
      return deadline <= today;
    });
  });

  /**
   * 进行中的课程（今日）
   */
  const activeCourses = computed(() => {
    return todayCourses.value.filter((course) => course.status === "active");
  });

  // ==================== Actions ====================

  const blocks = { stats, todayCourses, todos, chartData, recentCourses };
  const blockState = ref(
    Object.fromEntries(
      Object.keys(blocks).map((key) => [
        key,
        { loading: false, error: null, loaded: false, updatedAt: null },
      ]),
    ),
  );
  let homeRevision = 0;
  async function loadHome(force = false) {
    if (!accountScope.value) return false;
    if (!force && !isStale()) return true;
    const revision = ++homeRevision;
    loading.value = true;
    error.value = null;
    const results = await Promise.allSettled([
      loadStats(),
      loadTodos(),
      loadChartData(),
      loadRecentCourses(),
    ]);
    if (revision !== homeRevision) return false;
    loading.value = false;
    if (
      results.every((result) => result.status === "fulfilled" && result.value)
    )
      lastUpdate.value = Date.now();
    return results.every(
      (result) => result.status === "fulfilled" && result.value,
    );
  }

  function beginRequest(channel, fields = []) {
    if (!accountScope.value) return null;
    requests.get(channel)?.controller.abort();
    const request = {
      controller: new globalThis.AbortController(),
      revision: scopeRevision,
      versions: new Map(),
    };
    for (const field of fields) {
      const version = (fieldVersions.get(field) || 0) + 1;
      fieldVersions.set(field, version);
      request.versions.set(field, version);
    }
    requests.set(channel, request);
    request.isCurrent = () =>
      request.revision === scopeRevision &&
      requests.get(channel) === request &&
      !request.controller.signal.aborted;
    request.canWrite = (field) =>
      request.isCurrent() &&
      fieldVersions.get(field) === request.versions.get(field);
    request.config = {
      signal: request.controller.signal,
      timeout: 15000,
      silentHttpError: true,
    };
    request.finish = () => {
      if (requests.get(channel) === request) requests.delete(channel);
    };
    return request;
  }

  function cancelPending() {
    scopeRevision++;
    homeRevision++;
    for (const state of Object.values(blockState.value)) state.loading = false;
    for (const request of requests.values()) request.controller.abort();
    requests.clear();
    fieldVersions.clear();
    loading.value = false;
  }

  /**
   * 加载仪表板总览数据
   * @param {boolean} forceRefresh - 是否强制刷新
   */
  async function loadOverview(forceRefresh = false) {
    if (!accountScope.value) return false;
    if (!forceRefresh && !isStale()) {
      return true;
    }

    const fields = Object.keys(blocks);
    const request = beginRequest("overview", fields);
    loading.value = true;
    error.value = null;

    try {
      const { data } = await fetchDashboardOverview(request.config);
      if (!request.isCurrent()) return false;
      const result = data?.data;
      if (
        !result ||
        !fields.every((field) => validBlock(field, result[field]))
      ) {
        throw new Error(t("dashboardStatus.invalidData"));
      }
      for (const field of fields) {
        if (request.canWrite(field) && result[field] != null) {
          blocks[field].value = result[field];
        }
      }
      if (fields.every(request.canWrite)) {
        lastUpdate.value = Date.now();
        hasLoaded.value = true;
      }
      return true;
    } catch (err) {
      if (!request.isCurrent()) return false;
      if (err.response?.status === 403) {
        reset();
        error.value = t("dashboardStatus.forbidden");
      } else {
        error.value = t("dashboardStatus.loadFailed");
      }
      throw err;
    } finally {
      if (request.isCurrent()) loading.value = false;
      request.finish();
    }
  }

  function validBlock(field, value) {
    const record = (item) =>
      item != null && typeof item === "object" && !Array.isArray(item);
    if (["todayCourses", "todos", "recentCourses"].includes(field)) {
      return Array.isArray(value) && value.every(record);
    }
    if (!value || typeof value !== "object" || Array.isArray(value))
      return false;
    return (
      field !== "chartData" ||
      (Array.isArray(value.weeklyStudyHours) &&
        value.weeklyStudyHours.every(
          (item) =>
            record(item) &&
            typeof item.date === "string" &&
            Number.isFinite(item.hours),
        ) &&
        Array.isArray(value.courseCompletion) &&
        value.courseCompletion.every(
          (item) =>
            record(item) &&
            typeof item.name === "string" &&
            Number.isFinite(item.value),
        ))
    );
  }

  async function loadBlock(field, fetcher) {
    const request = beginRequest(field, [field]);
    if (!request) return false;
    const state = blockState.value[field];
    state.loading = true;
    state.error = null;
    try {
      const { data } = await fetcher(request.config);
      if (!request.canWrite(field)) return false;
      if (!validBlock(field, data?.data))
        throw new Error(t("dashboardStatus.invalidData"));
      blocks[field].value = data.data;
      state.loaded = true;
      state.updatedAt = Date.now();
      hasLoaded.value = true;
      lastUpdate.value = null;
      return true;
    } catch (err) {
      if (!request.canWrite(field)) return false;
      state.error = t("dashboardStatus.loadFailed");
      if (err.response?.status === 403) {
        reset();
        error.value = t("dashboardStatus.forbidden");
      }
      throw err;
    } finally {
      if (request.canWrite(field)) state.loading = false;
      request.finish();
    }
  }

  /**
   * 加载学习统计数据
   */
  async function loadStats() {
    return loadBlock("stats", fetchLearningStats);
  }

  /**
   * 加载今日课程安排
   */
  async function loadTodaySchedule() {
    return loadBlock("todayCourses", fetchTodaySchedule);
  }

  /**
   * 加载待办事项
   */
  async function loadTodos() {
    return loadBlock("todos", (config) => fetchTodoList({ limit: 5 }, config));
  }

  /**
   * 加载图表数据
   */
  async function loadChartData(days = 7) {
    return loadBlock("chartData", (config) =>
      fetchProgressChartData({ days }, config),
    );
  }

  /**
   * 加载最近课程
   */
  async function loadRecentCourses() {
    return loadBlock("recentCourses", (config) =>
      fetchRecentCourses({ limit: 8 }, config),
    );
  }

  /**
   * 强制刷新所有数据
   */
  async function refresh() {
    return loadOverview(true);
  }

  /**
   * 重置store状态
   */
  function reset() {
    cancelPending();
    loading.value = false;
    error.value = null;
    lastUpdate.value = null;
    hasLoaded.value = false;
    for (const key of Object.keys(blockState.value))
      blockState.value[key] = {
        loading: false,
        error: null,
        loaded: false,
        updatedAt: null,
      };
    stats.value = {
      studyHours: null,
      studyHoursChange: null,
      pendingAssignments: null,
      urgentDeadline: null,
      courseProgress: null,
      ranking: null,
      rankingChange: null,
    };
    todayCourses.value = [];
    todos.value = [];
    chartData.value = {
      weeklyStudyHours: [],
      courseCompletion: [],
    };
    recentCourses.value = [];
  }

  // Clear before the next render, including logout and changes without a page mount.
  watch(accountScope, reset, { flush: "sync" });
  onScopeDispose(cancelPending);

  return {
    // 状态
    blockState,
    loadHome,
    loading,
    error,
    lastUpdate,
    hasLoaded,
    stats,
    todayCourses,
    todos,
    chartData,
    recentCourses,
    accountScope,

    // 计算属性
    needsRefresh,
    isStale,
    urgentTodos,
    activeCourses,

    // Actions
    loadOverview,
    loadStats,
    loadTodaySchedule,
    loadTodos,
    loadChartData,
    loadRecentCourses,
    refresh,
    reset,
    cancelPending,
  };
});
