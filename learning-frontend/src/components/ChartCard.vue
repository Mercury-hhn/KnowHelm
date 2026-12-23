<template>
  <el-card class="chart-card">
    <div class="chart-card__header">
      <div>
        <h3 class="chart-card__title">{{ title }}</h3>
        <p v-if="subtitle" class="chart-card__subtitle">{{ subtitle }}</p>
      </div>
      <slot name="action"></slot>
    </div>
    <div v-if="error" class="chart-card__error">
      <el-alert type="error" :title="error" :closable="false" show-icon />
    </div>
    <div v-else class="chart-card__body">
      <el-skeleton :loading="loading" animated :rows="4">
        <div
          v-if="hasSeries"
          ref="chartRef"
          class="chart-card__canvas"
          :style="{ height }"
        ></div>
        <p v-else class="chart-card__empty">
          {{ t("sharedComponents.chartCard.empty") }}
        </p>
      </el-skeleton>
    </div>
  </el-card>
</template>

<script setup>
import { computed } from "vue";
import { useI18n } from "vue-i18n";
import { useChart } from "../hooks/useChart";

const props = defineProps({
  title: { type: String, required: true },
  subtitle: { type: String, default: "" },
  option: { type: Object, default: () => ({}) },
  loading: { type: Boolean, default: false },
  height: { type: String, default: "320px" },
  error: { type: String, default: "" },
});

const optionRef = computed(() => props.option);
const hasSeries = computed(() => {
  const option = optionRef.value || {};
  if (Array.isArray(option.series)) {
    return option.series.some((item) =>
      Array.isArray(item?.data) ? item.data.length : !!item,
    );
  }
  return false;
});
const { chartRef, getChartInstance } = useChart(optionRef);

const getDataURL = (options) => getChartInstance()?.getDataURL(options) || "";

defineExpose({
  getChartInstance,
  getDataURL,
});
const { t } = useI18n();
</script>

<style scoped>
.chart-card {
  border: none;
  border-radius: 18px;
  background: var(--color-surface);
  box-shadow: var(--shadow-soft);
  display: flex;
  flex-direction: column;
  gap: var(--space-md);
}

.chart-card__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: var(--space-md);
}

.chart-card__title {
  margin: 0;
  font-size: 1.15rem;
  font-weight: 600;
  color: var(--color-heading);
}

.chart-card__subtitle {
  margin: 0.35rem 0 0;
  font-size: 0.88rem;
  color: var(--color-muted);
}

.chart-card__body {
  width: 100%;
}

.chart-card__canvas {
  width: 100%;
}

.chart-card__empty {
  margin: 0;
  padding: 3rem 0;
  text-align: center;
  color: var(--color-muted);
}

.chart-card__error {
  width: 100%;
}

.chart-card :deep(.el-card__body) {
  padding: 28px 28px 24px;
}

.chart-card :deep(.el-skeleton__item) {
  margin-top: 0;
}

@media (max-width: 768px) {
  .chart-card :deep(.el-card__body) {
    padding: 20px;
  }
}
</style>
