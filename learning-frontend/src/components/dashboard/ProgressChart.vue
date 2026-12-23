<template>
  <div class="progress-chart">
    <span ref="fontScaleRef" class="chart-font-scale" aria-hidden="true"></span>
    <div class="chart-header">
      <div class="chart-title-wrap">
        <h3 class="chart-title">{{ t("dashboardStatus.chartTitle") }}</h3>
        <div
          v-if="activeTab === 'trend' && totalHours > 0"
          class="chart-headline tabular-nums"
        >
          <span class="chart-headline__value">{{ formattedTotalHours }}</span>
          <span class="chart-headline__unit">{{ t("dashboardStatus.hoursUnit") }}</span>
        </div>
      </div>

      <div
        class="chart-tabs"
        role="group"
        :aria-label="t('dashboardStatus.chartTitle')"
      >
        <button
          v-for="tab in tabs"
          :key="tab.value"
          type="button"
          class="chart-tab-btn"
          :class="{ 'is-active': activeTab === tab.value }"
          :aria-pressed="activeTab === tab.value"
          @click="activeTab = tab.value"
        >
          {{ tab.label }}
        </button>
      </div>
    </div>

    <p v-if="!hasData" class="chart-empty">
      {{ t("dashboardStatus.chartEmpty") }}
    </p>
    <div v-show="hasData" class="chart-container">
      <div
        v-show="activeTab === 'trend'"
        ref="trendChartRef"
        class="chart"
        role="img"
        :aria-label="trendSummary"
      ></div>
      <div
        v-show="activeTab === 'distribution'"
        ref="pieChartRef"
        class="chart"
        role="img"
        :aria-label="distributionSummary"
      ></div>
    </div>

    <p v-if="hasData" class="chart-scope">
      <span v-if="rangeLabel">{{ rangeLabel }} · </span>
      {{ chartData.timezone || t("dashboardStatus.serverTimezoneUnknown") }} ·
      {{ t("dashboardStatus.chartUnits") }}
    </p>
  </div>
</template>

<script setup>
import {
  ref,
  computed,
  watch,
  onMounted,
  onBeforeUnmount,
  nextTick,
} from "vue";
import { useI18n } from "vue-i18n";
import echarts from "@/utils/echarts";
import { useTheme } from "@/hooks/useTheme";

const props = defineProps({
  chartData: {
    type: Object,
    default: () => ({
      weeklyStudyHours: [],
      courseCompletion: [],
    }),
  },
});

const activeTab = ref("trend");
const { t, locale } = useI18n();
const { isDark } = useTheme();

const tabs = computed(() => [
  { label: t("dashboardStatus.trend"), value: "trend" },
  { label: t("dashboardStatus.distribution"), value: "distribution" },
]);

const weeklyList = computed(() => props.chartData.weeklyStudyHours || []);
const totalHours = computed(() =>
  weeklyList.value.reduce((sum, item) => sum + (Number(item?.hours) || 0), 0),
);
const formattedTotalHours = computed(() => totalHours.value.toFixed(1));
const rangeLabel = computed(() => {
  if (!weeklyList.value.length) return "";
  const first = weeklyList.value[0]?.date;
  const last = weeklyList.value.at(-1)?.date;
  return first && last ? `${first} — ${last}` : "";
});

const hasData = computed(() =>
  activeTab.value === "trend"
    ? weeklyList.value.length > 0
    : props.chartData.courseCompletion?.some((item) => item.value > 0),
);

const trendSummary = computed(() =>
  weeklyList.value.map((item) => `${item.date}: ${item.hours}h`).join("; "),
);

const distributionSummary = computed(() =>
  (props.chartData.courseCompletion || [])
    .map((item) => `${item.name}: ${item.value}`)
    .join("; "),
);

const trendChartRef = ref(null);
const pieChartRef = ref(null);
const fontScaleRef = ref(null);
let trendChart = null;
let pieChart = null;
let active = false;
let themeObserver;
let resizeObserver;

const readTokens = () => {
  const styles = getComputedStyle(document.documentElement);
  const dark =
    isDark.value ||
    document.documentElement.getAttribute("data-theme") === "dark" ||
    document.documentElement.classList.contains("dark");
  const get = (name, fallback) => styles.getPropertyValue(name).trim() || fallback;

  return {
    dark,
    surface1: get("--surface-1", dark ? "#11161d" : "#ffffff"),
    surfaceElevated: get("--surface-elevated", dark ? "#1a222d" : "#ffffff"),
    borderDefault: get("--border-default", dark ? "rgba(255,255,255,0.12)" : "#e6e3dc"),
    borderSubtle: get("--border-subtle", dark ? "rgba(255,255,255,0.08)" : "rgba(31,35,41,0.08)"),
    textPrimary: get("--text-primary", dark ? "#ede9e0" : "#1f2329"),
    textSecondary: get("--text-secondary", dark ? "#9ea8b5" : "#5c636e"),
    primary: get("--color-primary", dark ? "#5da9e9" : "#195d92"),
    seal: get("--color-seal", dark ? "#d46a58" : "#9e3e2f"),
    barSlate: dark ? "#55718a" : "#647e96",
    barSlateDim: dark ? "rgba(85, 113, 138, 0.45)" : "rgba(100, 126, 150, 0.35)",
  };
};

const formatDayTick = (raw) => {
  if (!raw) return "";
  const match = String(raw).match(/(\d{4})-(\d{2})-(\d{2})/);
  if (!match) return String(raw).slice(-3);
  const date = new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]));
  const zhDays = ["日", "一", "二", "三", "四", "五", "六"];
  const enDays = ["Su", "Mo", "Tu", "We", "Th", "Fr", "Sa"];
  return locale.value === "en-US" ? enDays[date.getDay()] : zhDays[date.getDay()];
};

const buildTrendOption = (palette) => {
  const rows = weeklyList.value;
  const maxVal = Math.max(...rows.map((r) => Number(r.hours) || 0), 0);
  const peakIndex = rows.findIndex((r) => (Number(r.hours) || 0) === maxVal && maxVal > 0);

  return {
    animationDuration: 240,
    grid: { left: 6, right: 6, top: 14, bottom: 24, containLabel: false },
    tooltip: {
      trigger: "axis",
      axisPointer: { type: "none" },
      backgroundColor: palette.surfaceElevated,
      borderColor: palette.borderDefault,
      borderWidth: 1,
      padding: [8, 10],
      textStyle: { color: palette.textPrimary, fontSize: 12 },
      formatter: (params) => {
        const item = params?.[0];
        if (!item) return "";
        const source = rows[item.dataIndex];
        return `<div style="font-variant-numeric:tabular-nums"><strong>${source?.date || item.name}</strong><br/>${Number(item.value || 0).toFixed(1)} h</div>`;
      },
    },
    xAxis: {
      type: "category",
      data: rows.map((r) => formatDayTick(r.date)),
      axisLine: { lineStyle: { color: palette.borderDefault, width: 1 } },
      axisTick: { show: false },
      axisLabel: {
        color: palette.textSecondary,
        fontSize: 11,
        margin: 8,
      },
    },
    yAxis: {
      type: "value",
      show: false,
      min: 0,
    },
    series: [
      {
        type: "bar",
        barWidth: 18,
        data: rows.map((r, idx) => {
          const val = Number(r.hours) || 0;
          const isPeak = idx === peakIndex;
          return {
            value: val,
            itemStyle: {
              color: isPeak
                ? palette.seal
                : val > 0
                  ? palette.barSlate
                  : palette.barSlateDim,
              borderRadius: [4, 4, 0, 0],
            },
          };
        }),
      },
    ],
  };
};

const buildPieOption = (palette) => {
  const rows = (props.chartData.courseCompletion || []).filter((item) => item.value > 0);
  const colors = [
    palette.primary,
    palette.seal,
    palette.barSlate,
    palette.dark ? "#4ac48a" : "#1e7a50",
    palette.dark ? "#e5a443" : "#b86b11",
  ];

  return {
    animationDuration: 240,
    color: colors,
    tooltip: {
      trigger: "item",
      backgroundColor: palette.surfaceElevated,
      borderColor: palette.borderDefault,
      borderWidth: 1,
      textStyle: { color: palette.textPrimary, fontSize: 12 },
    },
    legend: {
      bottom: 0,
      icon: "circle",
      itemWidth: 8,
      itemHeight: 8,
      textStyle: { color: palette.textSecondary, fontSize: 12 },
    },
    series: [
      {
        type: "pie",
        radius: ["48%", "72%"],
        center: ["50%", "44%"],
        avoidLabelOverlap: true,
        itemStyle: {
          borderColor: palette.surface1,
          borderWidth: 2,
          borderRadius: 4,
        },
        label: { show: false },
        data: rows,
      },
    ],
  };
};

const initCharts = () => {
  if (!active) return;
  if (trendChartRef.value && !trendChart) {
    trendChart = echarts.init(trendChartRef.value);
  }
  if (pieChartRef.value && !pieChart) {
    pieChart = echarts.init(pieChartRef.value);
  }
  updateCharts();
};

const updateCharts = () => {
  if (!active) return;
  const palette = readTokens();
  if (trendChart && activeTab.value === "trend" && weeklyList.value.length > 0) {
    trendChart.setOption(buildTrendOption(palette), true);
  }
  if (
    pieChart &&
    activeTab.value === "distribution" &&
    props.chartData.courseCompletion?.some((i) => i.value > 0)
  ) {
    pieChart.setOption(buildPieOption(palette), true);
  }
};

const handleResize = () => {
  trendChart?.resize();
  pieChart?.resize();
};

watch(
  [() => props.chartData, activeTab, locale, isDark],
  async () => {
    await nextTick();
    updateCharts();
    handleResize();
  },
  { deep: true },
);

onMounted(() => {
  active = true;
  initCharts();
  window.addEventListener("resize", handleResize);
  if (window.ResizeObserver && trendChartRef.value?.parentElement) {
    resizeObserver = new window.ResizeObserver(handleResize);
    resizeObserver.observe(trendChartRef.value.parentElement);
    if (fontScaleRef.value) resizeObserver.observe(fontScaleRef.value);
  }
  themeObserver = new window.MutationObserver(updateCharts);
  themeObserver.observe(document.documentElement, {
    attributes: true,
    attributeFilter: ["data-theme", "style", "class"],
  });
});

onBeforeUnmount(() => {
  active = false;
  window.removeEventListener("resize", handleResize);
  resizeObserver?.disconnect();
  resizeObserver = null;
  themeObserver?.disconnect();
  themeObserver = null;
  trendChart?.dispose();
  pieChart?.dispose();
  trendChart = null;
  pieChart = null;
});
</script>

<style scoped>
.progress-chart {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.chart-font-scale {
  position: absolute;
  width: 1rem;
  height: 0;
  pointer-events: none;
  visibility: hidden;
}

.chart-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.chart-title-wrap {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.chart-title {
  margin: 0;
  font-size: var(--font-size-base);
  font-weight: 600;
  color: var(--text-primary);
}

.chart-headline {
  display: flex;
  align-items: baseline;
  gap: 4px;
}

.chart-headline__value {
  font-family: var(--font-serif);
  font-size: 1.65rem;
  font-weight: 600;
  line-height: 1.1;
  color: var(--text-primary);
}

.chart-headline__unit {
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
}

.chart-tabs {
  display: inline-flex;
  padding: 2px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
}

.chart-tab-btn {
  min-height: 28px;
  padding: 0 10px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-secondary);
  font-size: var(--font-size-2xs);
  font-weight: 500;
  cursor: pointer;
  transition:
    background-color var(--transition-fast),
    color var(--transition-fast);
}

.chart-tab-btn.is-active {
  background: var(--surface-1);
  color: var(--text-primary);
  box-shadow: var(--shadow-xs);
}

.chart-container {
  width: 100%;
  height: 184px;
}

.chart {
  width: 100%;
  height: 100%;
}

.chart-scope {
  margin: 0;
  font-size: var(--font-size-2xs);
  color: var(--text-tertiary);
}

.chart-empty {
  margin: 18px 0;
  font-size: var(--font-size-sm);
  color: var(--text-secondary);
}

@media (max-width: 640px), (pointer: coarse) {
  .chart-tab-btn {
    min-height: 44px;
    padding: 0 12px;
  }
}
</style>
