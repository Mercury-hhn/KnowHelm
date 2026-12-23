<template>
  <div class="peer-review-tasks-page">
    <el-card class="page-header">
      <h2>我的互评任务</h2>
      <p class="subtitle">参与同学作业互评，提升学习效果</p>
    </el-card>

    <section
      v-if="loading"
      class="peer-state"
      role="status"
      aria-live="polite"
      data-testid="peer-review-tasks-loading"
    >
      <el-icon class="is-loading" aria-hidden="true"><LoaderCircle /></el-icon>
      <span>{{ t("studentPeerReview.tasks.loading") }}</span>
    </section>

    <section
      v-else-if="loadError"
      class="peer-state peer-state--error"
      role="alert"
      data-testid="peer-review-tasks-error"
    >
      <p>{{ t("studentPeerReview.tasks.loadError") }}</p>
      <el-button type="primary" plain :loading="loading" @click="fetchTasks">
        {{ t("studentPeerReview.actions.retry") }}
      </el-button>
    </section>

    <el-tabs v-else v-model="activeTab" class="tasks-tabs">
      <el-tab-pane label="待互评" name="pending">
        <div
          v-if="!pendingTasks.length"
          class="peer-empty"
          data-testid="peer-review-empty-pending"
        >
          <ClipboardList aria-hidden="true" class="peer-empty__icon" />
          <p>暂无待互评任务</p>
        </div>
        <div v-else class="tasks-grid">
          <el-card
            v-for="task in pendingTasks"
            :key="taskKey(task)"
            class="task-card task-card--interactive"
            shadow="hover"
            role="link"
            tabindex="0"
            :aria-label="`开始互评：${task.assignmentTitle || '未命名作业'}`"
            @click="goToSubmit(task)"
            @keydown.enter.prevent="goToSubmit(task)"
          >
            <template #header>
              <div class="card-header">
                <span class="task-title">{{ task.assignmentTitle }}</span>
                <el-tag :type="getDeadlineType(task.deadline)">
                  {{ formatDeadline(task.deadline) }}
                </el-tag>
              </div>
            </template>
            <div class="task-content">
              <div class="info-row">
                <span class="label">提交时间：</span>
                <span class="value">{{
                  formatDateTime(task.submittedAt)
                }}</span>
              </div>
              <div class="info-row">
                <span class="label">评分上限：</span>
                <span class="value">{{ task.maxScore ?? 100 }} 分</span>
              </div>
              <div class="info-row">
                <span class="label">截止时间：</span>
                <span class="value">{{ formatDateTime(task.deadline) }}</span>
              </div>
            </div>
            <div class="task-actions">
              <span class="task-action-label" aria-hidden="true">开始互评</span>
            </div>
          </el-card>
        </div>
      </el-tab-pane>

      <el-tab-pane
        :label="t('studentPeerReview.tasks.finishedTab')"
        name="completed"
      >
        <div
          v-if="!completedTasks.length"
          class="peer-empty"
          data-testid="peer-review-empty-completed"
        >
          <ClipboardList aria-hidden="true" class="peer-empty__icon" />
          <p>{{ t("studentPeerReview.tasks.finishedEmpty") }}</p>
        </div>
        <div v-else class="tasks-grid">
          <el-card
            v-for="task in completedTasks"
            :key="taskKey(task)"
            class="task-card completed"
            shadow="hover"
          >
            <template #header>
              <div class="card-header">
                <span class="task-title">{{ task.assignmentTitle }}</span>
                <el-tag :type="task.submitted ? 'success' : 'info'">{{
                  task.submitted
                    ? "已完成"
                    : t("studentPeerReview.submit.closed")
                }}</el-tag>
              </div>
            </template>
            <div class="task-content">
              <div class="info-row">
                <span class="label">提交时间：</span>
                <span class="value">{{
                  formatDateTime(task.submittedAt)
                }}</span>
              </div>
              <div class="info-row">
                <span class="label">我的评分：</span>
                <span class="value highlight">{{
                  task.submitted ? `${task.score} 分` : "-"
                }}</span>
              </div>
              <div class="info-row">
                <span class="label">评语：</span>
                <span class="value">{{ task.comment || "-" }}</span>
              </div>
            </div>
          </el-card>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-backtop
      class="peer-review-backtop"
      :right="40"
      :bottom="40"
      role="button"
      tabindex="0"
      aria-label="返回页面顶部"
      @keydown.enter.prevent="scrollToTop"
      @keydown.space.prevent="scrollToTop"
    />
  </div>
</template>

<script setup>
import { ref, computed, onBeforeUnmount, onMounted, watch } from "vue";
import { useRouter } from "vue-router";
import { ElMessage } from "element-plus";
import { ClipboardList, LoaderCircle } from "lucide-vue-next";
import http from "@/api/http";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "@/store/auth";

const auth = useAuthStore();
const router = useRouter();
const { t } = useI18n();
const activeTab = ref("pending");
const allTasks = ref([]);
const loading = ref(false);
const loadError = ref(false);

// 待互评任务
const pendingTasks = computed(() => {
  return allTasks.value.filter(
    (task) =>
      !task.submitted &&
      task.status !== "COMPLETED" &&
      task.taskStatus !== "CLOSED",
  );
});

const completedTasks = computed(() => {
  return allTasks.value.filter(
    (task) =>
      task.submitted ||
      task.status === "COMPLETED" ||
      task.taskStatus === "CLOSED",
  );
});

let fetchRequestId = 0;
const fetchTasks = async () => {
  const requestId = ++fetchRequestId;
  allTasks.value = [];
  loading.value = true;
  loadError.value = false;
  if (!auth.isAuthenticated) {
    loading.value = false;
    return;
  }
  try {
    const response = await http.get("/api/peer-review/my-tasks");
    if (requestId !== fetchRequestId) return;
    if (response.data.code === 0) {
      allTasks.value = response.data.data || [];
    } else {
      loadError.value = true;
      ElMessage.error(response.data.msg || "获取互评任务失败");
    }
  } catch (error) {
    if (requestId !== fetchRequestId) return;
    loadError.value = true;
    console.error("Failed to fetch peer review tasks:", error);
    ElMessage.error("获取互评任务失败");
  } finally {
    if (requestId === fetchRequestId) loading.value = false;
  }
};

onBeforeUnmount(() => {
  fetchRequestId += 1;
});

const taskKey = (task) => `${task.taskId}-${task.submissionId}`;

const goToSubmit = (task) => {
  router.push({
    name: "PeerReviewSubmit",
    params: { id: task.taskId },
    query: { submissionId: task.submissionId },
  });
};

const scrollToTop = () => {
  const reduceMotion = window.matchMedia?.(
    "(prefers-reduced-motion: reduce)",
  ).matches;
  window.scrollTo({ top: 0, behavior: reduceMotion ? "auto" : "smooth" });
};

const formatDeadline = (deadline) => {
  if (!deadline) return "未设置";
  const now = new Date();
  const deadlineDate = new Date(deadline);
  const diffMs = deadlineDate - now;
  const diffDays = Math.ceil(diffMs / (1000 * 60 * 60 * 24));

  if (diffDays < 0) {
    return "已逾期";
  } else if (diffDays === 0) {
    return "今天截止";
  } else if (diffDays === 1) {
    return "明天截止";
  } else if (diffDays <= 3) {
    return `${diffDays}天后截止`;
  } else {
    return `还有${diffDays}天`;
  }
};

const getDeadlineType = (deadline) => {
  if (!deadline) return "info";
  const now = new Date();
  const deadlineDate = new Date(deadline);
  const diffMs = deadlineDate - now;
  const diffDays = Math.ceil(diffMs / (1000 * 60 * 60 * 24));

  if (diffDays < 0) {
    return "danger";
  } else if (diffDays <= 1) {
    return "warning";
  } else if (diffDays <= 3) {
    return "info";
  } else {
    return "success";
  }
};

const formatDateTime = (dateStr) => {
  if (!dateStr) return "-";
  const date = new Date(dateStr);
  return date.toLocaleString("zh-CN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  });
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.isAuthenticated,
  ],
  fetchTasks,
  { flush: "sync" },
);

onMounted(() => {
  fetchTasks();
});
</script>

<style scoped>
.peer-review-tasks-page {
  font-size: 1rem;
  overflow-wrap: anywhere;
  --el-font-size-base: 0.875rem;
  padding: 20px;
  max-width: 1400px;
  margin: 0 auto;
  font-family: var(
    --font-body,
    "MiSans",
    "HarmonyOS Sans SC",
    "Microsoft YaHei",
    sans-serif
  );
  box-sizing: border-box;
  overflow-x: clip;
}

.page-header {
  margin-bottom: 24px;
}

.page-header h2 {
  margin: 0 0 8px 0;
  font-family: var(--font-serif);
  font-size: 1.75rem;
  font-weight: 600;
  letter-spacing: -0.015em;
  color: var(--text-primary);
  text-wrap: balance;
}

.subtitle {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  text-wrap: pretty;
}

.tasks-tabs {
  background: var(--surface-1);
  border: 1px solid var(--border-default);
  box-shadow: var(--shadow-1);
  padding: 20px;
  border-radius: var(--radius-card);
  min-width: 0;
}

.tasks-tabs :deep(.el-tabs__item) {
  font-size: 0.875rem !important;
  height: auto !important;
  min-height: 44px;
  line-height: 1.5 !important;
  white-space: normal;
}

.tasks-tabs :deep(.el-tabs__item:focus-visible) {
  outline: 2px solid var(--primary);
  outline-offset: -2px;
}

@media (forced-colors: active) {
  .tasks-tabs :deep(.el-tabs__item:focus-visible) {
    outline-color: Highlight;
  }
}

.peer-state :deep(.el-button) {
  font-size: 0.875rem;
  height: auto;
  min-height: 44px;
  line-height: 1.4;
  white-space: normal;
  padding-block: 8px;
}

.tasks-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 350px), 1fr));
  gap: 20px;
  margin-top: 20px;
}

.peer-empty {
  display: grid;
  justify-items: center;
  gap: 12px;
  min-height: 180px;
  padding: 36px 16px;
  color: var(--text-secondary);
  text-align: center;
}

.peer-empty__icon {
  width: 44px;
  height: 44px;
  padding: 10px;
  color: var(--color-primary);
  background: var(--surface-2);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
}

.peer-empty p {
  margin: 0;
  font-size: 0.875rem;
  line-height: 1.6;
}

.peer-state {
  display: flex;
  min-height: 150px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 24px;
  color: var(--text-secondary);
  text-align: center;
}

.peer-state p {
  margin: 0;
  line-height: 1.6;
}

.peer-state--error {
  color: var(--color-seal);
}

.task-card {
  min-width: 0;
  max-width: 100%;
}

.task-card--interactive {
  cursor: pointer;
  transition:
    transform var(--motion-duration-standard, 200ms)
      var(--ease-out-quart, ease-out),
    opacity var(--motion-duration-standard, 200ms)
      var(--ease-out-quart, ease-out);
}

.task-card :deep(.el-card__header),
.task-card :deep(.ep-card__header),
.task-card :deep(.el-card__body),
.task-card :deep(.ep-card__body) {
  min-width: 0;
}

.task-card--interactive:hover {
  transform: translateY(-4px);
}

.task-card--interactive:focus-visible {
  outline: 3px solid rgba(var(--color-primary-rgb, 25, 93, 146), 0.34);
  outline-offset: 3px;
}

.task-card.completed {
  opacity: 0.9;
}

:global(.peer-review-backtop) {
  position: fixed !important;
  z-index: 900;
  display: flex;
  width: 44px;
  height: 44px;
  align-items: center;
  justify-content: center;
  color: var(--color-primary, #2563eb);
  background: var(--color-surface, #ffffff);
  border: 1px solid var(--color-border, #d9e2ec);
  border-radius: 50%;
  box-shadow: var(--shadow-base, 0 10px 24px rgba(15, 23, 42, 0.14));
  cursor: pointer;
  transition:
    transform var(--transition-fast, 160ms) ease-out,
    box-shadow var(--transition-fast, 160ms) ease-out;
}

:global(.peer-review-backtop:hover) {
  transform: translateY(-1px);
  box-shadow: var(--shadow-lg, 0 16px 32px rgba(15, 23, 42, 0.18));
}

:global(.peer-review-backtop .ep-backtop__icon),
:global(.peer-review-backtop .el-backtop__icon) {
  display: inline-flex;
  width: 20px;
  height: 20px;
}

:global(.peer-review-backtop svg) {
  width: 20px;
  height: 20px;
}

.card-header {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: flex-start;
  gap: 8px;
}

.task-title {
  font-weight: 600;
  font-size: 1rem;
  color: var(--text-primary);
  flex: 1 1 0;
  min-width: 0;
  overflow-wrap: anywhere;
  text-wrap: balance;
  line-height: 1.45;
}

.task-content {
  margin: 16px 0;
}

.info-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 4px 8px;
  margin-bottom: 12px;
  font-size: 0.875rem;
}

.info-row .label {
  color: var(--text-tertiary);
  min-width: 0;
  flex: 0 0 5.5em;
}

.info-row .value {
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}

.info-row .value.highlight {
  color: var(--color-primary);
  font-weight: 600;
}

.task-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px solid var(--border-subtle);
}

.task-action-label {
  display: inline-flex;
  min-width: 96px;
  min-height: 44px;
  align-items: center;
  justify-content: center;
  padding: 8px 16px;
  border-radius: var(--radius-md);
  background: var(--color-primary);
  color: var(--text-inverse);
  font-weight: 600;
  line-height: 1.35;
}

@media (max-width: 768px) {
  .peer-review-tasks-page {
    padding: 16px;
  }

  .tasks-grid {
    grid-template-columns: 1fr;
  }

  .tasks-tabs {
    padding: 14px;
  }

  .card-header {
    align-items: flex-start;
    gap: 12px;
  }
}

@media (max-width: 560px) {
  .peer-review-tasks-page {
    padding: 12px;
  }

  .page-header {
    margin-bottom: 16px;
  }

  .page-header h2 {
    font-size: 1.25rem;
  }

  .tasks-tabs {
    padding: 12px;
  }

  .task-actions {
    justify-content: stretch;
  }

  .task-action-label {
    width: 100%;
  }
}

@media (max-width: 992px) {
  :global(.peer-review-backtop) {
    right: max(16px, env(safe-area-inset-right)) !important;
    bottom: calc(128px + env(safe-area-inset-bottom)) !important;
  }
}

@media (prefers-reduced-motion: reduce) {
  :global(.peer-review-backtop) {
    transition: none;
  }

  :global(.peer-review-backtop:hover) {
    transform: none;
  }

  .task-card--interactive,
  .task-card--interactive:hover {
    transform: none;
    transition: none;
  }
}
</style>
