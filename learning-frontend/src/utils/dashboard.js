import echarts from "@/utils/echarts";
import { translate as t } from "@/i18n";

const toNumberList = (values = []) =>
  values.map((value) => {
    const numeric = Number(value);
    return Number.isFinite(numeric) ? numeric : 0;
  });

export const roundToOne = (value) => {
  const numeric = Number(value);
  if (!Number.isFinite(numeric)) {
    return 0;
  }
  return Math.round(numeric * 10) / 10;
};

const buildStudyGradient = () => {
  const factory = echarts?.graphic?.LinearGradient;
  if (factory) {
    return new factory(0, 0, 0, 1, [
      { offset: 0, color: "#2563eb" },
      { offset: 1, color: "#60a5fa" },
    ]);
  }
  return "#2563eb";
};

export const buildStudyHoursOption = (labels = [], hours = []) => {
  const seriesData = toNumberList(hours);
  if (!Array.isArray(labels) || !labels.length || !seriesData.length) {
    return { series: [] };
  }

  return {
    color: ["#2563eb"],
    tooltip: {
      extraCssText:
        "backdrop-filter: blur(12px); border-radius: 12px; box-shadow: 0 8px 24px rgba(0,0,0,0.08); border: 1px solid rgba(255,255,255,0.4);",
      backgroundColor: "rgba(255,255,255,0.7)",
      borderColor: "transparent",
      textStyle: { color: "#1e293b" },
      trigger: "axis",
      formatter: (items) => {
        const item = Array.isArray(items) ? items[0] : items;
        if (!item) return "";
        return `${item.name}<br/>${t("dashboardUtils.studyHours.tooltip", { value: roundToOne(item.value) })}`;
      },
    },
    grid: { left: 40, right: 20, bottom: 30, top: 40 },
    xAxis: {
      type: "category",
      data: labels,
      axisTick: { alignWithLabel: true },
    },
    yAxis: {
      type: "value",
      min: 0,
      axisLabel: { formatter: "{value} h" },
      splitLine: { lineStyle: { color: "rgba(0,0,0,0.03)" } },
    },
    series: [
      {
        name: t("dashboardUtils.studyHours.name"),
        type: "bar",
        barWidth: 24,
        itemStyle: {
          borderRadius: [8, 8, 0, 0],
          color: buildStudyGradient(),
        },
        data: seriesData.map(roundToOne),
      },
    ],
  };
};

export const buildClassProgressOption = (items = []) => {
  let labels = [];
  let submissionSeries = [];
  let gradedSeries = [];
  if (Array.isArray(items) && items.length) {
    labels = items.map(
      (item) => item.name || t("dashboardUtils.classProgress.unnamedClass"),
    );
    submissionSeries = toNumberList(
      items.map((item) => item.submissionRate ?? 0),
    );
    gradedSeries = toNumberList(items.map((item) => item.gradedRate ?? 0));
  } else {
    labels = [t("common.noData")];
    submissionSeries = [0];
    gradedSeries = [0];
  }

  return {
    color: ["#2563eb", "#16a34a"],
    tooltip: {
      extraCssText:
        "backdrop-filter: blur(12px); border-radius: 12px; box-shadow: 0 8px 24px rgba(0,0,0,0.08); border: 1px solid rgba(255,255,255,0.4);",
      backgroundColor: "rgba(255,255,255,0.7)",
      borderColor: "transparent",
      textStyle: { color: "#1e293b" },
      trigger: "axis",
      formatter: (params) =>
        params
          .map(
            (param) =>
              `${param.marker}${t("dashboardUtils.classProgress.percentTooltip", { name: param.seriesName, value: roundToOne(param.value) })}`,
          )
          .join("<br/>"),
    },
    legend: {
      top: 0,
      data: [
        t("dashboardUtils.classProgress.submissionRate"),
        t("dashboardUtils.classProgress.gradedRate"),
      ],
    },
    grid: { left: 40, right: 20, bottom: 40, top: 40 },
    xAxis: {
      type: "category",
      data: labels,
      axisTick: { alignWithLabel: true },
    },
    yAxis: {
      type: "value",
      min: 0,
      max: 100,
      axisLabel: { formatter: "{value}%" },
      splitLine: { lineStyle: { color: "rgba(0,0,0,0.03)" } },
    },
    series: [
      {
        name: t("dashboardUtils.classProgress.submissionRate"),
        type: "bar",
        barGap: "30%",
        data: submissionSeries.map(roundToOne),
      },
      {
        name: t("dashboardUtils.classProgress.gradedRate"),
        type: "bar",
        data: gradedSeries.map(roundToOne),
      },
    ],
  };
};
