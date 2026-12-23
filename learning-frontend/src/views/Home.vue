<template>
  <div class="home-page" :aria-busy="dashboardStore.loading">
    <HeroBanner />

    <section v-if="dashboardStore.error" class="dashboard-error" role="alert">
      <p>{{ dashboardStore.error }}</p>
      <el-button @click="loadDashboardData(true)">
        {{ t("common.retry") }}
      </el-button>
    </section>

    <template v-else>
      <DashboardBlock
        variant="stats"
        :state="state('stats')"
        :label="t('dashboardStatus.statistics')"
        @retry="retry('loadStats')"
      >
        <DashboardStats :stats="dashboardStore.stats" />
      </DashboardBlock>

      <div class="dashboard-editorial">
        <div class="dashboard-main">
          <DashboardBlock
            :state="state('recentCourses')"
            :label="t('dashboardStatus.recentCourses')"
            @retry="retry('loadRecentCourses')"
          >
            <RecentCourses :courses="dashboardStore.recentCourses" />
          </DashboardBlock>

          <DashboardBlock
            :state="state('todos')"
            :label="t('dashboardStatus.todoTitle')"
            @retry="retry('loadTodos')"
          >
            <TodoList
              :todos="dashboardStore.todos"
              @todo-click="handleTodoClick"
              @view-all="router.push('/assignments')"
            />
          </DashboardBlock>
        </div>

        <aside class="dashboard-aside">
          <DashboardBlock
            :state="state('chartData')"
            :label="t('dashboardStatus.chartTitle')"
            @retry="retry('loadChartData')"
          >
            <ProgressChart :chart-data="dashboardStore.chartData" />
          </DashboardBlock>

          <MiniCalendarCard :todos="dashboardStore.todos" />
        </aside>
      </div>
    </template>
  </div>
</template>

<script setup>
import { watch, onMounted, onBeforeUnmount } from "vue";
import { useI18n } from "vue-i18n";
import { useRouter } from "vue-router";
import { ElButton } from "element-plus";
import DashboardBlock from "@/components/dashboard/DashboardBlock.vue";
import { useDashboardStore } from "@/store/dashboard";
import HeroBanner from "@/components/dashboard/HeroBanner.vue";
import DashboardStats from "@/components/dashboard/DashboardStats.vue";
import TodoList from "@/components/dashboard/TodoList.vue";
import ProgressChart from "@/components/dashboard/ProgressChart.vue";
import RecentCourses from "@/components/dashboard/RecentCourses.vue";
import MiniCalendarCard from "@/components/dashboard/MiniCalendarCard.vue";

const router = useRouter();
const dashboardStore = useDashboardStore();
const { t } = useI18n();

let refreshInterval = null;
let mounted = false;

const state = (key) => dashboardStore.blockState[key];

async function retry(method) {
  try {
    await dashboardStore[method]();
  } catch {
    /* Inline block state owns errors. */
  }
}

watch(
  () => dashboardStore.accountScope,
  (scope) => {
    if (mounted && scope) void loadDashboardData();
  },
);

onMounted(() => {
  mounted = true;
  // A submitted assignment may have changed while this page was unmounted.
  void loadDashboardData(true);

  refreshInterval = setInterval(() => {
    if (!dashboardStore.loading && dashboardStore.isStale()) {
      void loadDashboardData();
    }
  }, 60000);
});

onBeforeUnmount(() => {
  mounted = false;
  dashboardStore.cancelPending();
  if (refreshInterval) {
    clearInterval(refreshInterval);
  }
});

async function loadDashboardData(force = false) {
  if (!mounted || !dashboardStore.accountScope) return;
  try {
    await dashboardStore.loadHome(force);
  } catch {
    // The store exposes a persistent inline error and retry action.
  }
}

function handleTodoClick(todo) {
  if (todo?.type === "assignment" && todo.id != null) {
    router.push({
      path: "/assignments",
      query: { assignmentId: String(todo.id) },
    });
    return;
  }
  if (todo?.type === "quiz") {
    const quizId = todo.quizId ?? todo.id;
    if (quizId != null) {
      router.push(`/quiz/${quizId}/attempt`);
      return;
    }
  }
  if (todo?.courseId) {
    router.push(`/course/${todo.courseId}`);
    return;
  }
  const routes = {
    assignment: "/assignments",
    discussion: "/messages",
    quiz: "/courses",
    reading: "/courses",
  };
  router.push(routes[todo?.type] || "/assignments");
}
</script>

<style scoped>
.home-page {
  min-height: 60vh;
  padding: 0;
  position: relative;
}

.dashboard-error {
  margin-bottom: var(--space-5);
  padding: 12px 16px;
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  width: fit-content;
  min-width: min(100%, 340px);
  max-width: min(100%, 560px);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-1);
  overflow-wrap: anywhere;
}

.dashboard-error p {
  margin: 0;
  font-size: var(--font-size-sm);
  color: var(--text-secondary);
}

.dashboard-error :deep(.el-button) {
  min-height: 36px;
}

.dashboard-editorial {
  display: grid;
  grid-template-columns: minmax(0, 1.85fr) minmax(300px, 1fr);
  gap: 44px;
  align-items: start;
}

.dashboard-main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 36px;
}

.dashboard-aside {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 28px;
}

@media (max-width: 1024px) {
  .dashboard-editorial {
    grid-template-columns: 1fr;
    gap: 32px;
  }
}
</style>
