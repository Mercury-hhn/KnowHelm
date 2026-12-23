<template>
  <dl class="dashboard-stats" :aria-label="t('dashboardStatus.statistics')">
    <div v-for="stat in statsData" :key="stat.key" class="stat-item">
      <dt class="stat-label">{{ stat.label }}</dt>
      <dd class="stat-value" :class="{ 'is-unavailable': stat.unavailable }">
        <span>{{ stat.displayValue }}</span><small v-if="stat.unit" class="stat-unit">{{ stat.unit }}</small>
      </dd>
      <dd class="stat-context">{{ stat.context }}</dd>
    </div>
  </dl>
</template>

<script setup>
import { computed } from "vue";
import { useI18n } from "vue-i18n";

const props = defineProps({ stats: { type: Object, required: true } });
const { t, locale } = useI18n();

const formatNumber = (value) =>
  new Intl.NumberFormat(locale?.value || "zh-CN", {
    maximumFractionDigits: 1,
  }).format(value);

const makeMetric = (value, unit = "") => {
  if (!Number.isFinite(value)) {
    return {
      displayValue: t("dashboardStatus.unavailable"),
      unit: "",
      unavailable: true,
    };
  }
  return {
    displayValue: formatNumber(value),
    unit,
    unavailable: false,
  };
};

const statsData = computed(() => [
  {
    key: "hours",
    label: t("dashboardStatus.studyHours"),
    ...makeMetric(props.stats.studyHours, "h"),
    context: t("dashboardStatus.thisWeek"),
  },
  {
    key: "todos",
    label: t("dashboardStatus.pendingAssignments"),
    ...makeMetric(props.stats.pendingAssignments),
    context: t("dashboardStatus.pendingHint"),
  },
  {
    key: "progress",
    label: t("dashboardStatus.courseProgress"),
    ...makeMetric(props.stats.courseProgress, "%"),
    context: t("dashboardStatus.progressHint"),
  },
  {
    key: "rank",
    label: t("dashboardStatus.ranking"),
    ...(props.stats.ranking > 0
      ? {
          displayValue: `#${formatNumber(props.stats.ranking)}`,
          unit: "",
          unavailable: false,
        }
      : {
          displayValue: t("dashboardStatus.unavailable"),
          unit: "",
          unavailable: true,
        }),
    context: t("dashboardStatus.rankingHint"),
  },
]);
</script>

<style scoped>
.dashboard-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  margin: 0 0 var(--space-7);
  border-top: 1.5px solid var(--text-primary);
  border-bottom: 1px solid var(--border-default);
}

.stat-item {
  min-width: 0;
  padding: 20px 20px 24px 0;
  position: relative;
}

.stat-item + .stat-item {
  padding-left: 24px;
  border-left: 1px solid var(--border-subtle);
}

.stat-label {
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: 500;
  line-height: 1.4;
}

dd {
  margin: 0;
}

.stat-value {
  margin-block: 10px 6px;
  font-family: var(--font-serif);
  font-size: 1.75rem;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  line-height: 1.15;
  letter-spacing: -0.015em;
  color: var(--text-primary);
  overflow-wrap: anywhere;
}

.stat-value.is-unavailable {
  font-family: var(--font-sans);
  font-size: 1rem;
  font-weight: 500;
  color: var(--text-tertiary);
  line-height: 1.6;
}

.stat-unit {
  font-family: var(--font-sans);
  font-size: 0.85rem;
  font-weight: 500;
  letter-spacing: 0;
  color: var(--text-secondary);
  margin-left: 2px;
}

.stat-context {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: 1.45;
}

@media (max-width: 900px) {
  .dashboard-stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .stat-item {
    padding: 16px 16px 20px 0;
  }

  .stat-item + .stat-item {
    padding-left: 0;
    border-left: none;
  }

  .stat-item:nth-child(even) {
    padding-left: 20px;
    border-left: 1px solid var(--border-subtle);
  }

  .stat-item:nth-child(-n + 2) {
    border-bottom: 1px solid var(--border-subtle);
  }
}
</style>
