<template>
  <section class="teach-analytics-card">
    <header class="teach-analytics__header">
      <div>
        <span class="teach-analytics__eyebrow">
          {{ t("teach.widgets.analytics.eyebrow") }}
        </span>
        <h2 class="teach-analytics__title">
          {{ t("teach.widgets.analytics.title") }}
        </h2>
        <p class="teach-analytics__subtitle">
          {{ t("teach.widgets.analytics.subtitle") }}
        </p>
      </div>
      <div class="teach-analytics__badge">
        <BarChart3 :size="18" />
        <span>{{ t("teach.widgets.analytics.chartKicker") }}</span>
      </div>
    </header>

    <div class="teach-analytics__stats">
      <article
        v-for="stat in stats"
        :key="stat.key"
        class="teach-analytics__stat"
      >
        <div class="teach-analytics__icon">
          <component :is="stat.icon" :size="18" />
        </div>
        <div class="teach-analytics__stat-copy">
          <strong>{{ stat.value }}</strong>
          <span>{{ stat.label }}</span>
          <small>{{ stat.note }}</small>
        </div>
        <div class="teach-analytics__meter">
          <span :style="{ width: `${stat.percent}%` }"></span>
        </div>
      </article>
    </div>

    <section class="teach-analytics__panel">
      <div class="teach-analytics__panel-copy">
        <span>{{ t("teach.widgets.analytics.chartKicker") }}</span>
        <h3>{{ t("teach.widgets.analytics.chartTitle") }}</h3>
        <p>{{ t("teach.widgets.analytics.chartDescription") }}</p>
      </div>
      <div class="teach-analytics__signal-list">
        <article
          v-for="signal in signals"
          :key="signal.label"
          class="teach-analytics__signal"
        >
          <div class="teach-analytics__signal-copy">
            <strong>{{ signal.label }}</strong>
            <p>{{ signal.note }}</p>
          </div>
          <span class="teach-analytics__signal-value">{{ signal.value }}</span>
        </article>
      </div>
    </section>
  </section>
</template>

<script setup>
import { computed } from "vue";
import { useI18n } from "vue-i18n";
import { BarChart3, BookOpen, FileText, User } from "lucide-vue-next";

const { t } = useI18n();

const stats = computed(() =>
  [
    { key: "activeStudents", icon: User, value: "128", percent: 82 },
    { key: "courseInteractions", icon: BookOpen, value: "15", percent: 68 },
    { key: "assignmentCompletion", icon: FileText, value: "82%", percent: 82 },
  ].map((item) => ({
    ...item,
    label: t(`teach.widgets.analytics.stats.${item.key}.label`),
    note: t(`teach.widgets.analytics.stats.${item.key}.note`),
  })),
);

const signals = computed(() => [
  {
    label: t("teach.widgets.analytics.signals.window.label"),
    note: t("teach.widgets.analytics.signals.window.note"),
    value: t("teach.widgets.analytics.signals.window.value"),
  },
  {
    label: t("teach.widgets.analytics.signals.backlog.label"),
    note: t("teach.widgets.analytics.signals.backlog.note"),
    value: t("teach.widgets.analytics.signals.backlog.value"),
  },
  {
    label: t("teach.widgets.analytics.signals.completion.label"),
    note: t("teach.widgets.analytics.signals.completion.note"),
    value: t("teach.widgets.analytics.signals.completion.value"),
  },
]);
</script>

<style scoped>
.teach-analytics-card {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 20px 22px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
}

.teach-analytics__header {
  display: flex;
  justify-content: space-between;
  gap: 14px;
  align-items: flex-start;
}

.teach-analytics__eyebrow,
.teach-analytics__badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: var(--font-size-2xs);
  font-weight: 600;
  color: var(--color-seal);
}

.teach-analytics__title {
  margin: 6px 0 0;
  font-family: var(--font-serif);
  font-size: 1.35rem;
  font-weight: 600;
  letter-spacing: -0.01em;
  color: var(--text-primary);
}

.teach-analytics__subtitle {
  margin: 8px 0 0;
  max-width: 58ch;
  color: var(--text-secondary);
  font-size: 0.9rem;
  line-height: 1.65;
}

.teach-analytics__badge {
  padding: 6px 10px;
  border-radius: var(--radius-sm);
  border: 1px solid rgba(var(--color-primary-rgb), 0.18);
  background: var(--color-primary-soft);
  color: var(--color-primary);
  white-space: nowrap;
}

.teach-analytics__stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.teach-analytics__stat {
  display: grid;
  grid-template-columns: 40px minmax(0, 1fr);
  gap: 12px;
  align-items: start;
  padding: 16px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-2);
}

.teach-analytics__icon {
  width: 40px;
  height: 40px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: var(--radius-md);
  background: var(--color-primary-soft);
  color: var(--color-primary);
}

.teach-analytics__stat-copy {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.teach-analytics__stat-copy strong {
  font-family: var(--font-serif);
  font-variant-numeric: tabular-nums;
  font-size: 1.65rem;
  font-weight: 600;
  line-height: 1.15;
  color: var(--text-primary);
}

.teach-analytics__stat-copy span {
  color: var(--text-primary);
  font-size: 0.875rem;
  font-weight: 600;
}

.teach-analytics__stat-copy small {
  color: var(--text-secondary);
  font-size: 0.8125rem;
  line-height: 1.55;
}

.teach-analytics__meter {
  grid-column: 1 / -1;
  height: 6px;
  border-radius: var(--radius-pill);
  background: var(--border-subtle);
  overflow: hidden;
}

.teach-analytics__meter span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--color-primary);
}

.teach-analytics__panel {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 280px;
  gap: 14px;
  align-items: stretch;
  padding: 16px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-2);
}

.teach-analytics__panel-copy span {
  display: inline-flex;
  font-size: var(--font-size-2xs);
  font-weight: 600;
  color: var(--color-seal);
}

.teach-analytics__panel-copy h3 {
  margin: 6px 0 0;
  font-family: var(--font-serif);
  font-size: 1.1rem;
  font-weight: 600;
  color: var(--text-primary);
}

.teach-analytics__panel-copy p {
  margin: 8px 0 0;
  max-width: 58ch;
  color: var(--text-secondary);
  font-size: 0.9rem;
  line-height: 1.65;
}

.teach-analytics__signal-list {
  display: grid;
  gap: 10px;
}

.teach-analytics__signal {
  display: flex;
  gap: 14px;
  justify-content: space-between;
  align-items: flex-start;
  padding: 12px 14px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
}

.teach-analytics__signal-copy strong {
  display: block;
  color: var(--text-primary);
}

.teach-analytics__signal-copy p {
  margin: 4px 0 0;
  color: var(--text-secondary);
  font-size: 0.85rem;
  line-height: 1.55;
}

.teach-analytics__signal-value {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 82px;
  padding: 6px 10px;
  border-radius: var(--radius-sm);
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-variant-numeric: tabular-nums;
  font-weight: 600;
  white-space: nowrap;
}

@media (max-width: 960px) {
  .teach-analytics__header,
  .teach-analytics__panel {
    grid-template-columns: 1fr;
  }

  .teach-analytics__header {
    display: flex;
    flex-direction: column;
  }

  .teach-analytics__badge {
    align-self: flex-start;
  }
}

@media (max-width: 768px) {
  .teach-analytics-card {
    padding: 16px;
  }

  .teach-analytics__stats,
  .teach-analytics__panel {
    grid-template-columns: 1fr;
  }

  .teach-analytics__signal {
    flex-direction: column;
  }
}
</style>
