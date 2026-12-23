<template>
  <div class="todo-list">
    <div class="todo-header">
      <h2 class="todo-title">
        <span class="section-marker" aria-hidden="true"></span>
        <span>{{ t("dashboardStatus.todoTitle") }}</span>
      </h2>
      <el-button
        v-if="todos.length > 0"
        link
        type="primary"
        size="small"
        @click="handleViewAll"
      >
        {{ t("dashboardStatus.viewAllTodos") }}
      </el-button>
    </div>

    <EmptyState
      v-if="todos.length === 0"
      type="assignment"
      :title="t('dashboardStatus.noTodos')"
      :description="t('dashboardStatus.noTodosHint')"
      size="small"
    />

    <div v-else class="todo-items">
      <div
        v-for="todo in displayTodos"
        :key="todo.id"
        class="todo-item"
        :class="getUrgencyClass(todo)"
      >
        <button
          type="button"
          class="todo-content"
          @click="handleTodoClick(todo)"
        >
          <span class="todo-dot" aria-hidden="true"></span>
          <span class="todo-main">
            <span class="todo-name">{{ todo.name }}</span>
            <span class="todo-type">
              <component :is="getTypeIcon(todo.type)" :size="13" aria-hidden="true" />
              <span>{{ getTypeLabel(todo.type) }}</span>
            </span>
          </span>
          <span class="todo-tail">
            <span class="todo-deadline">{{ formatDeadline(todo) }}</span>
            <span class="todo-action">
              <span>{{ t("dashboardStatus.goComplete") }}</span>
              <ArrowUpRight :size="14" aria-hidden="true" />
            </span>
          </span>
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from "vue";
import { useI18n } from "vue-i18n";
import { ElButton } from "element-plus";
import {
  ArrowUpRight,
  BookOpen as Reading,
  FileText as Document,
  MessageCircle as ChatDotRound,
  Pencil as Edit,
} from "lucide-vue-next";
import EmptyState from "@/components/common/EmptyState.vue";

const { t } = useI18n();

const props = defineProps({
  todos: {
    type: Array,
    default: () => [],
  },
  maxDisplay: {
    type: Number,
    default: 5,
  },
});

const emit = defineEmits(["todo-click", "view-all"]);

const displayTodos = computed(() => props.todos.slice(0, props.maxDisplay));

function getTypeIcon(type) {
  const iconMap = {
    assignment: Document,
    quiz: Edit,
    discussion: ChatDotRound,
    reading: Reading,
  };
  return iconMap[type] || Document;
}

function getTypeLabel(type) {
  const labelMap = {
    assignment: t("dashboardStatus.todoAssignment"),
    quiz: t("dashboardStatus.todoQuiz"),
    discussion: t("dashboardStatus.todoDiscussion"),
    reading: t("dashboardStatus.todoReading"),
  };
  return labelMap[type] || t("dashboardStatus.todoTask");
}

function getDaysUntilDeadline(deadline) {
  if (!deadline) return null;
  const now = new Date();
  const [year, month, day] = deadline.slice(0, 10).split("-").map(Number);
  const target = Date.UTC(year, month - 1, day);
  if (!Number.isFinite(target)) return null;
  const today = Date.UTC(now.getFullYear(), now.getMonth(), now.getDate());
  return Math.round((target - today) / 86400000);
}

function getUrgencyClass(todo) {
  const serverClasses = {
    overdue: "urgency-overdue",
    "urgent-today": "urgency-today",
    "urgent-soon": "urgency-soon",
    upcoming: "urgency-upcoming",
  };
  if (serverClasses[todo.urgency]) return serverClasses[todo.urgency];
  if (todo.dueAt && new Date(todo.dueAt) < new Date()) return "urgency-overdue";
  const days = getDaysUntilDeadline(todo.deadline);
  if (days === null) return "urgency-none";
  if (days < 0) return "urgency-overdue";
  if (days === 0) return "urgency-today";
  if (days <= 3) return "urgency-soon";
  return "urgency-upcoming";
}

function formatDeadline(todo) {
  const deadline = todo.deadline;
  if (todo.urgency === "overdue") return t("dashboardStatus.overdue");
  if (todo.urgency === "urgent-today") return t("dashboardStatus.dueToday");
  if (todo.dueAt && !todo.urgency && new Date(todo.dueAt) < new Date())
    return t("dashboardStatus.overdue");
  if (!deadline) return t("dashboardStatus.noDeadline");
  const days = getDaysUntilDeadline(deadline);
  if (days === null) return t("dashboardStatus.noDeadline");
  if (days < 0)
    return t("dashboardStatus.overdueDays", { days: Math.abs(days) });
  if (days === 0) return t("dashboardStatus.dueToday");
  if (days === 1) return t("dashboardStatus.dueTomorrow");
  if (days <= 7) return t("dashboardStatus.dueInDays", { days });

  const date = new Date(`${deadline.slice(0, 10)}T00:00:00`);
  const month = date.getMonth() + 1;
  const day = date.getDate();
  return t("dashboardStatus.dueOn", { month, day });
}

function handleTodoClick(todo) {
  emit("todo-click", todo);
}

function handleViewAll() {
  emit("view-all");
}
</script>

<style scoped>
.todo-list {
  min-width: 0;
}

.todo-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  border-bottom: 1px solid var(--border-default);
  padding-bottom: 12px;
}

.todo-title {
  margin: 0;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: var(--font-size-base);
  font-weight: 600;
  color: var(--text-primary);
}

.section-marker {
  width: 2.5px;
  height: 14px;
  border-radius: 1px;
  background: var(--text-primary);
}

.todo-header :deep(button),
.todo-header :deep(.el-button.is-link) {
  min-height: 0;
  height: auto;
  padding: 4px;
  font-size: var(--font-size-xs);
  font-weight: 500;
  color: var(--color-primary);
  background: transparent;
  border: none;
  box-shadow: none;
}

.todo-header :deep(.el-button.is-link:hover) {
  color: var(--color-primary-hover);
  text-decoration: underline;
  background: transparent;
}

.todo-items {
  display: flex;
  flex-direction: column;
}

.todo-item {
  border-bottom: 1px solid var(--border-subtle);
}

.todo-content {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 14px;
  width: 100%;
  min-height: 52px;
  padding: 14px 8px;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-primary);
  text-align: start;
  font: inherit;
  cursor: pointer;
  overflow-wrap: anywhere;
  transition: background-color var(--transition-fast);
}

.todo-content:hover {
  background: var(--surface-2);
}

.todo-content:hover .todo-name {
  color: var(--color-primary);
}

.todo-content:focus-visible {
  outline: 2px solid var(--border-focus);
  outline-offset: -2px;
}

.todo-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  border: 1.5px solid var(--text-tertiary);
  background: transparent;
  flex-shrink: 0;
}

.urgency-overdue .todo-dot,
.urgency-today .todo-dot {
  border-color: var(--color-seal);
  background: var(--color-seal);
}

.urgency-soon .todo-dot {
  border-color: var(--color-warning);
}

.todo-main {
  display: grid;
  gap: 4px;
  min-width: 0;
}

.todo-name {
  font-size: var(--font-size-sm);
  font-weight: 600;
  color: var(--text-primary);
  line-height: 1.35;
  overflow-wrap: anywhere;
  transition: color var(--transition-fast);
}

.todo-type {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.todo-tail {
  display: inline-flex;
  align-items: center;
  gap: 16px;
  flex-shrink: 0;
}

.todo-deadline {
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.urgency-overdue .todo-deadline,
.urgency-today .todo-deadline {
  padding: 2px 8px;
  border-radius: var(--radius-xs);
  background: var(--color-seal-soft);
  color: var(--color-seal);
  font-weight: 600;
}

.todo-action {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--font-size-xs);
  font-weight: 500;
  color: var(--color-primary);
  white-space: nowrap;
}

@media (max-width: 640px) {
  .todo-header :deep(button),
  .todo-header :deep(.el-button.is-link) {
    min-height: 44px;
    padding: 0 8px;
  }

  .todo-content {
    grid-template-columns: auto minmax(0, 1fr);
    gap: 10px;
  }

  .todo-tail {
    grid-column: 2;
    justify-content: space-between;
    padding-top: 2px;
  }
}

@media (pointer: coarse) {
  .todo-header :deep(button),
  .todo-header :deep(.el-button.is-link) {
    min-height: 44px;
    padding: 0 8px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .todo-content,
  .todo-name {
    transition: none;
  }
}
</style>
