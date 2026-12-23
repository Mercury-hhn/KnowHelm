import { roundToOne } from "./dashboard";
import { translate as t } from "@/i18n";

const clampPercent = (value) => {
  const numeric = Number(value);
  if (!Number.isFinite(numeric)) {
    return 0;
  }
  return Math.max(0, Math.min(100, numeric));
};

export const toPercentString = (value, { fallback = "--" } = {}) => {
  const bounded = clampPercent(value);
  if (!Number.isFinite(bounded)) {
    return fallback;
  }
  return `${roundToOne(bounded)}%`;
};

export const secondsToHours = (seconds) => {
  const numeric = Number(seconds);
  if (!Number.isFinite(numeric) || numeric <= 0) {
    return 0;
  }
  return roundToOne(numeric / 3600);
};

const hasSeriesData = (series = []) =>
  Array.isArray(series) &&
  series.some((item) => {
    if (Array.isArray(item)) {
      return item.some((value) => Number(value) > 0);
    }
    return Number(item) > 0;
  });

/**
 * 构建教师报表的趋势折线图配置：展示提交、批改、课堂互动及学习时长趋势。
 */
export const buildReportTrendOption = ({
  dates = [],
  submissions = [],
  graded = [],
  activities = [],
  studySeconds = [],
} = {}) => {
  if (
    !Array.isArray(dates) ||
    !dates.length ||
    !hasSeriesData([submissions, graded, activities, studySeconds])
  ) {
    return { series: [] };
  }

  const studyHours = studySeconds.map((value) => secondsToHours(value));

  return {
    color: ["#2563eb", "#16a34a", "#f97316", "#8b5cf6"],
    tooltip: {
      extraCssText:
        "backdrop-filter: blur(12px); border-radius: 12px; box-shadow: 0 8px 24px rgba(0,0,0,0.08); border: 1px solid rgba(255,255,255,0.4);",
      backgroundColor: "rgba(255,255,255,0.7)",
      borderColor: "transparent",
      textStyle: { color: "#1e293b" },
      trigger: "axis",
      formatter: (items) => {
        if (!Array.isArray(items) || !items.length) {
          return "";
        }
        const rows = items.map((item) => {
          if (item.seriesName === t("teacherReportUtils.trend.studyHours")) {
            return `${item.marker}${t("teacherReportUtils.trend.studyHoursTooltip", { name: item.seriesName, value: roundToOne(item.value) })}`;
          }
          return `${item.marker}${t("teacherReportUtils.common.valueTooltip", { name: item.seriesName, value: item.value })}`;
        });
        return `${items[0].name}<br/>${rows.join("<br/>")}`;
      },
    },
    legend: {
      top: 0,
    },
    grid: { left: 46, right: 48, bottom: 36, top: 48 },
    xAxis: {
      type: "category",
      data: dates,
      axisTick: { alignWithLabel: true },
    },
    yAxis: [
      {
        type: "value",
        minInterval: 1,
        axisLabel: { formatter: "{value}" },
        splitLine: { lineStyle: { color: "rgba(0,0,0,0.03)" } },
      },
      {
        type: "value",
        min: 0,
        axisLabel: { formatter: "{value} h" },
        splitLine: { show: false },
      },
    ],
    series: [
      {
        name: t("teacherReportUtils.trend.submissions"),
        type: "line",
        smooth: true,
        data: submissions,
      },
      {
        name: t("teacherReportUtils.trend.graded"),
        type: "line",
        smooth: true,
        data: graded,
      },
      {
        name: t("teacherReportUtils.trend.activities"),
        type: "bar",
        barWidth: 16,
        itemStyle: { borderRadius: [4, 4, 0, 0] },
        data: activities,
      },
      {
        name: t("teacherReportUtils.trend.studyHours"),
        type: "line",
        yAxisIndex: 1,
        smooth: true,
        areaStyle: {
          opacity: 0.12,
        },
        data: studyHours,
      },
    ],
  };
};

/**
 * 构建 AI 采纳漏斗图配置。
 */
export const buildAiFunnelOption = (steps = []) => {
  if (
    !Array.isArray(steps) ||
    !steps.length ||
    !hasSeriesData([steps.map((item) => item?.value)])
  ) {
    return { series: [] };
  }

  return {
    color: ["#2563eb", "#22c55e", "#f97316", "#8b5cf6"],
    tooltip: {
      extraCssText:
        "backdrop-filter: blur(12px); border-radius: 12px; box-shadow: 0 8px 24px rgba(0,0,0,0.08); border: 1px solid rgba(255,255,255,0.4);",
      backgroundColor: "rgba(255,255,255,0.7)",
      borderColor: "transparent",
      textStyle: { color: "#1e293b" },
      trigger: "item",
      formatter: (item) =>
        `${item.name}<br/>${t("teacherReportUtils.funnel.count", { value: item.value })}`,
    },
    series: [
      {
        type: "funnel",
        left: "5%",
        top: 24,
        bottom: 12,
        width: "90%",
        min: 0,
        max: Math.max(...steps.map((item) => item.value || 0)),
        sort: "descending",
        gap: 6,
        label: {
          show: true,
          position: "inside",
          formatter: "{b}\n{c}",
        },
        labelLine: {
          show: false,
        },
        itemStyle: {
          borderColor: "#fff",
          borderWidth: 1,
        },
        data: steps,
      },
    ],
  };
};

const defaultHeatmapMetrics = [
  { key: "assignments", label: t("teacherReportUtils.heatmap.assignments") },
  { key: "submissions", label: t("teacherReportUtils.heatmap.submissions") },
  { key: "activities", label: t("teacherReportUtils.heatmap.activities") },
  {
    key: "completionRate",
    label: t("teacherReportUtils.heatmap.completionRate"),
    isPercent: true,
  },
];

/**
 * 构建班级活跃度热力图配置。
 */
export const buildClassHeatmapOption = (
  classes = [],
  { top = 6, metrics = defaultHeatmapMetrics } = {},
) => {
  if (!Array.isArray(classes) || !classes.length) {
    return { series: [] };
  }

  const topClasses = classes
    .slice()
    .sort((a, b) => (b.activities || 0) - (a.activities || 0))
    .slice(0, top);

  const yAxisLabels = topClasses.map(
    (item) => item.className || t("dashboardUtils.classProgress.unnamedClass"),
  );
  const xAxisLabels = metrics.map((metric) => metric.label);

  const maxValue = metrics.reduce((max, metric) => {
    const values = topClasses.map((item) => {
      const raw = item[metric.key] ?? 0;
      if (metric.isPercent) {
        return clampPercent(raw);
      }
      return Number(raw) || 0;
    });
    return Math.max(max, ...values);
  }, 0);

  const data = [];
  topClasses.forEach((item, rowIndex) => {
    metrics.forEach((metric, columnIndex) => {
      const raw = item[metric.key] ?? 0;
      const value = metric.isPercent ? clampPercent(raw) : Number(raw) || 0;
      data.push([columnIndex, rowIndex, value]);
    });
  });

  return {
    tooltip: {
      extraCssText:
        "backdrop-filter: blur(12px); border-radius: 12px; box-shadow: 0 8px 24px rgba(0,0,0,0.08); border: 1px solid rgba(255,255,255,0.4);",
      backgroundColor: "rgba(255,255,255,0.7)",
      borderColor: "transparent",
      textStyle: { color: "#1e293b" },
      position: "top",
      formatter: ([xIndex, yIndex, value]) => {
        const metric = metrics[xIndex];
        const classLabel = yAxisLabels[yIndex];
        const suffix = metric.isPercent ? "%" : "";
        return `${classLabel}<br/>${t("teacherReportUtils.common.valueTooltip", { name: metric.label, value: `${roundToOne(value)}${suffix}` })}`;
      },
    },
    grid: {
      top: 40,
      right: 30,
      bottom: 12,
      left: 120,
    },
    xAxis: {
      type: "category",
      data: xAxisLabels,
      splitArea: {
        show: true,
      },
    },
    yAxis: {
      type: "category",
      data: yAxisLabels,
      splitArea: {
        show: true,
      },
    },
    visualMap: {
      min: 0,
      max: maxValue || 1,
      calculable: false,
      orient: "horizontal",
      left: "center",
      bottom: 0,
      inRange: {
        color: ["#f8fafc", "#60a5fa", "#1d4ed8"],
      },
    },
    series: [
      {
        name: "class-heatmap",
        type: "heatmap",
        data,
        label: {
          show: false,
        },
        emphasis: {
          itemStyle: {
            shadowBlur: 10,
            shadowColor: "rgba(0, 0, 0, 0.25)",
          },
        },
      },
    ],
  };
};

export const sumBy = (items = [], key) =>
  items.reduce((total, item) => {
    const numeric = Number(item?.[key] ?? 0);
    return total + (Number.isFinite(numeric) ? numeric : 0);
  }, 0);
