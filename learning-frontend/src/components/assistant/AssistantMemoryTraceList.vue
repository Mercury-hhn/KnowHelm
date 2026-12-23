<template>
  <div class="memory-trace-panel">
    <div v-if="loading && !traces.length" class="memory-trace-empty">
      <span>{{ t("assistant.workspace.memory.loading") }}</span>
    </div>
    <div v-else-if="!traces.length" class="memory-trace-empty">
      <strong>{{ t("assistant.workspace.memory.layers.l1EmptyTitle") }}</strong>
      <span>{{ t("assistant.workspace.memory.layers.l1EmptyDesc") }}</span>
    </div>
    <ol v-else class="memory-trace-list">
      <li v-for="trace in traces" :key="trace.traceId" class="memory-trace-item">
        <header>
          <span class="memory-trace-badge">
            {{
              trace.traceType === "WRONG_QUESTION"
                ? t("assistant.workspace.memory.layers.wrongQuestionTag")
                : t("assistant.workspace.memory.layers.turnTag")
            }}
          </span>
          <time>{{ formatDate(trace.createdAt) }}</time>
        </header>
        <strong>{{ trace.title }}</strong>
        <p>{{ trace.snippet }}</p>
        <footer>
          <button
            type="button"
            class="memory-trace-jump"
            @click="$emit('jump', trace)"
          >
            {{ t("assistant.workspace.memory.layers.jumpSource") }}
          </button>
        </footer>
      </li>
    </ol>
  </div>
</template>

<script setup>
import { useI18n } from "vue-i18n";

defineProps({
  loading: { type: Boolean, default: false },
  traces: { type: Array, default: () => [] },
});

defineEmits(["jump"]);

const { t } = useI18n();

const formatDate = (value) => {
  if (!value) return "--";
  const d = new Date(value);
  return Number.isNaN(d.getTime())
    ? "--"
    : new Intl.DateTimeFormat(undefined, {
        dateStyle: "short",
        timeStyle: "short",
      }).format(d);
};
</script>

<style scoped>
.memory-trace-panel {
  display: grid;
  gap: 8px;
}

.memory-trace-empty {
  min-height: 140px;
  display: grid;
  place-items: center;
  align-content: center;
  gap: 6px;
  padding: 12px;
  border: 1px dashed rgba(var(--color-primary-rgb), 0.14);
  border-radius: 8px;
  background: var(--color-surface-hover);
  text-align: center;
}

.memory-trace-empty strong {
  color: var(--color-text);
  font-size: 0.88rem;
}

.memory-trace-empty span {
  color: var(--color-text-muted);
  font-size: 0.78rem;
}

.memory-trace-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  gap: 8px;
}

.memory-trace-item {
  display: grid;
  gap: 6px;
  padding: 10px;
  border-radius: 8px;
  background: var(--color-surface);
  box-shadow: inset 0 0 0 1px rgba(var(--color-primary-rgb), 0.1);
}

.memory-trace-item header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.memory-trace-item time {
  color: var(--color-text-muted);
  font-size: 0.72rem;
}

.memory-trace-badge {
  padding: 2px 8px;
  border-radius: 999px;
  background: rgba(var(--color-primary-rgb), 0.1);
  color: var(--color-primary);
  font-size: 11px;
  font-weight: 700;
}

.memory-trace-item strong {
  color: var(--color-text);
  font-size: 0.85rem;
  line-height: 1.45;
}

.memory-trace-item p {
  margin: 0;
  color: var(--color-text-secondary);
  font-size: 0.78rem;
  line-height: 1.5;
}

.memory-trace-jump {
  min-height: 30px;
  padding: 0 10px;
  border-radius: 6px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.16);
  background: var(--color-surface-hover);
  color: var(--color-primary);
  font-size: 0.76rem;
  font-weight: 700;
  cursor: pointer;
}
</style>
