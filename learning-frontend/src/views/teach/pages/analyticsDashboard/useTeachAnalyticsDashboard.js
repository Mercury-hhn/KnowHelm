import { computed, nextTick, onMounted, onUnmounted, ref, watch } from "vue";
import dayjs from "dayjs";
import { useAuthStore } from "@/store/auth";
import { useI18n } from "vue-i18n";
import { useRouter } from "vue-router";
import http from "@/api/http";
import { loadAuthenticatedBlob } from "@/utils/protectedAsset";
import notify from "@/utils/notify";
import { buildEvidenceNavigationTarget } from "@/utils/evidenceNavigation";
import { exportCourseReportPdf } from "@/utils/pdfExport";

export const TEACHANALYTICSDASHBOARD_CONTEXT_KEY = Symbol("TeachAnalyticsDashboardContext");

export function useTeachAnalyticsDashboard() {
const { t } = useI18n();

const router = useRouter();

const auth = useAuthStore();

let epoch = 0,
  dashboardRequest = 0,
  disposed = false,
  heatmapRequest = 0,
  timelineRequest = 0,
  funnelRequest = 0;

const current = (scope) =>
  !disposed &&
  scope === epoch &&
  auth.isAuthenticated &&
  ["TEACHER", "ADMIN"].includes(auth.profile?.role);

const known = (value) =>
  typeof value === "number" && Number.isFinite(value) && value >= 0;

const numeric = (value) => (known(value) ? value : null);

const textValue = (value) => (known(value) ? value : "—");

const validDataset = (key, value) =>
  key === "sections"
    ? Array.isArray(value)
    : key === "trends"
      ? Array.isArray(value?.dates) &&
        ["submissions", "graded", "activities"].every((field) =>
          Array.isArray(value?.[field]),
        )
      : key === "copilot"
        ? Array.isArray(value?.items)
        : !!value?.summary && typeof value.summary === "object";

const sourceKnown = ref({
  report: false,
  trends: false,
  sections: false,
  copilot: false,
  evaluation: false,
});

const heatmapData = ref(null),
  timelineData = ref(null),
  funnelData = ref(null);

const heatmapError = ref(false),
  timelineError = ref(false),
  funnelError = ref(false);

const rangeSnapshot = ref(null);

const exportReady = computed(
  () =>
    current(epoch) &&
    !loading.value &&
    sourceKnown.value.report &&
    !dashboardError.value,
);

const pdfReady = computed(() => false);

const period = ref("7d");

const loading = ref(false);

const dashboardError = ref(false);

const dashboardPartialFailure = ref(false);

const exporting = ref(false);

const exportingPdf = ref(false);

const stats = ref({});

const studentDetails = ref([]),
  riskRoster = ref([]);

const trendsPayload = ref({
  dates: [],
  submissions: [],
  graded: [],
  activities: [],
});

const sectionStats = ref([]);

const copilotItems = ref([]);

const evaluationData = ref({
  summary: {},
  cohortComparison: {},
  features: [],
  courses: [],
});

const trendChartRef = ref(null);

const difficultyChartRef = ref(null);

const heatmapRef = ref(null);

const heatmapLegendMax = ref(0);

const heatmapExRef = ref(null);

const timelineChartRef = ref(null);

const funnelChartRef = ref(null);

const heatmapClassId = ref(null);

const heatmapCourseId = ref(null);

const timelineStudentId = ref(null);

const timelineDays = ref(30);

const funnelCourseId = ref(null);

const loadingHeatmap = ref(false);

const loadingTimeline = ref(false);

const loadingFunnel = ref(false);

let heatmapExChart = null;

let timelineChart = null;

let funnelChart = null;

let trendChart = null;

let difficultyChart = null;

let heatmapChart = null;

let echartsLib = null;

let transparencyMediaQuery = null;

const reducedTransparencyQuery = "(prefers-reduced-transparency: reduce)";

const getTransparencyMediaQuery = () => {
  if (
    typeof window === "undefined" ||
    typeof window.matchMedia !== "function"
  ) {
    return null;
  }
  transparencyMediaQuery ||= window.matchMedia(reducedTransparencyQuery);
  return transparencyMediaQuery;
};

const prefersReducedTransparency = () =>
  getTransparencyMediaQuery()?.matches === true;

const chartTooltipSurface = () => {
  const styles = window.getComputedStyle(document.documentElement);
  return {
    renderMode: "richText",
    backgroundColor:
      styles.getPropertyValue("--surface-elevated").trim() || "#ffffff",
    borderColor: styles.getPropertyValue("--border-light").trim(),
    textStyle: { color: styles.getPropertyValue("--text-primary").trim() },
    extraCssText: prefersReducedTransparency()
      ? "backdrop-filter:none"
      : "border-radius:8px",
  };
};

const reduceMotion = () =>
  window.matchMedia?.("(prefers-reduced-motion: reduce)")?.matches ?? false;

const applyChartTheme = () => {
  const styles = window.getComputedStyle(document.documentElement),
    color = styles.getPropertyValue("--text-secondary").trim();
  [
    trendChart,
    difficultyChart,
    heatmapChart,
    heatmapExChart,
    timelineChart,
    funnelChart,
  ].forEach((chart) => {
    if (!chart) return;
    const option = chart.getOption?.() || {};
    const patch = {
      animation: !reduceMotion(),
      textStyle: { color },
      legend: { textStyle: { color } },
      tooltip: chartTooltipSurface(),
    };
    if (option.xAxis?.length)
      patch.xAxis = { axisLabel: { color }, nameTextStyle: { color } };
    if (option.yAxis?.length)
      patch.yAxis = { axisLabel: { color }, nameTextStyle: { color } };
    chart.setOption(patch);
  });
};

const extensionScopes = ref({ heatmap: "—", timeline: "—", funnel: "—" });

const dataTables = computed(() => [
  {
    key: "trends",
    title: t("teachAnalyticsDashboard.contract.trendsRaw"),
    known: sourceKnown.value.trends,
    scope: rangeSnapshot.value
      ? `${rangeSnapshot.value.start} — ${rangeSnapshot.value.end}`
      : "—",
    columns: [
      t("teachActivityLogPage.filters.dateRange"),
      t("teachAnalyticsDashboard.analysis.heatmap.submission"),
      t("teachAnalyticsDashboard.analysis.heatmap.graded"),
      t("teachAnalyticsDashboard.analysis.heatmap.activity"),
    ],
    rows: (trendsPayload.value.dates || []).map((date, index) => [
      date,
      ...["submissions", "graded", "activities"].map((key) =>
        numeric(trendsPayload.value[key]?.[index]),
      ),
    ]),
  },
  {
    key: "sections",
    title: t("teachAnalyticsDashboard.roster.sections.fallback", { id: "" }),
    known: sourceKnown.value.sections,
    scope: t("teachAnalyticsDashboard.contract.sectionRange"),
    columns: [
      t("teachAnalyticsDashboard.table.name"),
      t("teachAnalyticsDashboard.roster.sections.difficulty", { value: "" }),
    ],
    rows: sectionStats.value.map((item) => [
      item.sectionTitle || item.title || "—",
      numeric(item.difficulty),
    ]),
  },
  {
    key: "heatmap",
    title: t("teachAnalyticsDashboard.extensionCharts.heatmap.title"),
    known: heatmapData.value !== null,
    scope: extensionScopes.value.heatmap,
    columns: [
      t("teachAnalyticsDashboard.table.name"),
      t("teachAnalyticsDashboard.contract.section"),
      t("teachAnalyticsDashboard.table.progress"),
    ],
    rows: heatmapData.value
      ? heatmapData.value.students.flatMap((name, si) =>
          heatmapData.value.sections.map((title, ci) => [
            name,
            title,
            formatPercent(heatmapData.value.matrix[si]?.[ci]),
          ]),
        )
      : [],
  },
  {
    key: "timeline",
    title: t("teachAnalyticsDashboard.extensionCharts.timeline.title"),
    known: timelineData.value !== null,
    scope: extensionScopes.value.timeline,
    columns: [
      t("teachActivityLogPage.filters.dateRange"),
      t("teachAnalyticsDashboard.extensionCharts.timeline.minutes"),
    ],
    rows: (timelineData.value || []).map((item) => [
      item.date,
      numeric(item.minutes),
    ]),
  },
  {
    key: "funnel",
    title: t("teachAnalyticsDashboard.extensionCharts.funnel.title"),
    known: funnelData.value !== null,
    scope: extensionScopes.value.funnel,
    columns: [
      t("teachAnalyticsDashboard.table.name"),
      t("teachAnalyticsDashboard.contract.completedRecords"),
      t("teachAnalyticsDashboard.contract.sampleUsers"),
      t("teachAnalyticsDashboard.table.progress"),
    ],
    rows: (funnelData.value || []).map((item) => [
      item.sectionTitle,
      numeric(item.completed),
      numeric(item.total),
      formatPercent(item.rate),
    ]),
  },
]);

const PERIOD_OPTIONS = computed(() => [
  { value: "7d", label: t("teachAnalyticsDashboard.period.days7") },
  { value: "30d", label: t("teachAnalyticsDashboard.period.days30") },
  { value: "90d", label: t("teachAnalyticsDashboard.period.days90") },
]);

const setPeriod = async (nextPeriod) => {
  if (period.value === nextPeriod) {
    return;
  }
  period.value = nextPeriod;
  await loadDashboard();
};

const riskRows = computed(() => riskRoster.value.slice(0, 4));

const stableRows = computed(() =>
  [...studentDetails.value]
    .filter((item) => known(item.progress))
    .sort((a, b) => (Number(b.progress) || 0) - (Number(a.progress) || 0))
    .slice(0, 4),
);

const difficultSections = computed(() =>
  [...sectionStats.value]
    .map((item) => ({
      sectionName:
        item?.sectionTitle ||
        item?.title ||
        t("teachAnalyticsDashboard.roster.sections.fallback", {
          id: item?.sectionId || "-",
        }),
      difficulty: numeric(item?.difficulty),
    }))
    .sort((a, b) => b.difficulty - a.difficulty)
    .slice(0, 5),
);

const evaluationSummary = computed(() => evaluationData.value?.summary || {});

const evaluationComparison = computed(
  () => evaluationData.value?.cohortComparison || {},
);

const evaluationFeatures = computed(() =>
  Array.isArray(evaluationData.value?.features)
    ? evaluationData.value.features
    : [],
);

const evaluationCourses = computed(() =>
  Array.isArray(evaluationData.value?.courses)
    ? evaluationData.value.courses
    : [],
);

const hasTrendChartData = computed(() =>
  ["submissions", "graded", "activities"].some(
    (key) =>
      Array.isArray(trendsPayload.value?.[key]) &&
      trendsPayload.value[key].some((value) => Number(value) > 0),
  ),
);

const hasSectionChartData = computed(() =>
  sectionStats.value.some((item) => Number(item?.difficulty) > 0),
);

const openEvidence = (item) => {
  const target = buildEvidenceNavigationTarget(item, item?.courseId);
  if (target) {
    router.push(target);
    return;
  }
  notify.warning(t("teachAnalyticsDashboard.copilot.evidenceFallback"));
};

const difficultyLabel = (value) => {
  if (!known(value)) return "—";
  if (value >= 4.5)
    return t("teachAnalyticsDashboard.analysis.difficulty.hard");
  if (value >= 3)
    return t("teachAnalyticsDashboard.analysis.difficulty.medium");
  return t("teachAnalyticsDashboard.analysis.difficulty.steady");
};

const difficultyPercent = (value) =>
  known(value) ? Math.min(100, Math.round((value / 5) * 100)) : 0;

const formatPercent = (value) => (known(value) ? `${Math.round(value)}%` : "—");

const formatHours = (value) => (known(value) ? `${value.toFixed(1)}h` : "—");

const formatSigned = (value) => {
  if (typeof value !== "number" || !Number.isFinite(value)) return "—";
  return `${value > 0 ? "+" : ""}${value.toFixed(1)}`;
};

const featureLabel = (featureKey) => {
  const resolved = t(
    `teachAnalyticsDashboard.evaluation.features.labels.${featureKey}`,
  );
  return resolved.startsWith("teachAnalyticsDashboard.")
    ? featureKey
    : resolved;
};

const eventLabel = (eventType) => {
  const resolved = t(
    `teachAnalyticsDashboard.evaluation.features.events.${eventType}`,
  );
  return resolved.startsWith("teachAnalyticsDashboard.") ? eventType : resolved;
};

const focusNotes = computed(() => {
  if (!sourceKnown.value.report)
    return [t("teachAnalyticsDashboard.contract.unavailable")];
  const notes = [
    t("teachAnalyticsDashboard.focus.notes.overview", {
      activeRate: textValue(stats.value.activeRate),
      completionRate: textValue(stats.value.completionRate),
    }),
  ];

  if (riskRows.value.length) {
    notes.push(
      t("teachAnalyticsDashboard.focus.notes.riskPresent", {
        count: riskRows.value.length,
      }),
    );
  } else {
    notes.push(t("teachAnalyticsDashboard.focus.notes.riskAbsent"));
  }

  if (difficultSections.value[0]) {
    notes.push(
      t("teachAnalyticsDashboard.focus.notes.difficultSection", {
        section: difficultSections.value[0].sectionName,
      }),
    );
  }

  if (stableRows.value[0]) {
    notes.push(
      t("teachAnalyticsDashboard.focus.notes.stableSample", {
        name: stableRows.value[0].name,
      }),
    );
  }

  return notes.slice(0, 4);
});

const ensureEcharts = async () => {
  if (!echartsLib) {
    const module = await import("@/utils/echarts");
    echartsLib = module.default;
  }
  return echartsLib;
};

const resolveRange = () => {
  const days = period.value === "7d" ? 7 : period.value === "30d" ? 30 : 90;
  return {
    days,
    start: dayjs()
      .subtract(days - 1, "day")
      .format("YYYY-MM-DD"),
    end: dayjs().format("YYYY-MM-DD"),
  };
};

const formatShortDate = (value) => {
  if (!value) return "-";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) {
    return String(value);
  }
  return `${d.getMonth() + 1}/${d.getDate()}`;
};

const normalizeTrendSeries = (series, len) =>
  Array.from({ length: len }, (_, index) => numeric(series?.[index]));

const buildStudentRows = (report) => {
  const threshold = numeric(report?.alertSettings?.completionThreshold);
  return (Array.isArray(report?.classes) ? report.classes : []).map((item) => ({
    name:
      item.className ||
      t("teachAnalyticsDashboard.table.classFallback", { id: item.classId }),
    progress: null,
    studyHours: "—",
    activities: numeric(item.activities),
    submissionRate: numeric(item.completionRate),
    averageScore: null,
    lastActive: "—",
    risk:
      known(item.completionRate) && threshold != null
        ? item.completionRate < threshold
        : null,
  }));
};

const loadDashboard = async () => {
  const scope = epoch,
    request = ++dashboardRequest;
  if (!current(scope)) return;
  loading.value = true;
  sourceKnown.value = {
    report: false,
    trends: false,
    sections: false,
    copilot: false,
    evaluation: false,
  };
  stats.value = {};
  studentDetails.value = [];
  riskRoster.value = [];
  trendsPayload.value = {
    dates: [],
    submissions: [],
    graded: [],
    activities: [],
  };
  sectionStats.value = [];
  copilotItems.value = [];
  evaluationData.value = {};
  dashboardError.value = false;
  dashboardPartialFailure.value = false;
  try {
    const { start, end } = resolveRange();
    rangeSnapshot.value = { start, end };
    const [reportRes, trendsRes, sectionsRes, copilotRes, evaluationRes] =
      await Promise.allSettled([
        http.get("/api/stats/teacher/report", {
          params: { start, end },
          silentHttpError: true,
        }),
        http.get("/api/stats/teacher/report/trends", {
          params: { start, end },
          silentHttpError: true,
        }),
        http.get("/api/stats/teacher/sections", {
          params: { period: "week" },
          silentHttpError: true,
        }),
        http.get("/api/stats/teacher/copilot", {
          params: { start, end, limit: 4 },
          silentHttpError: true,
        }),
        http.get("/api/stats/teacher/innovation-evaluation", {
          params: { start, end },
          silentHttpError: true,
        }),
      ]);

    if (!current(scope) || request !== dashboardRequest) return;
    const responses = [
      reportRes,
      trendsRes,
      sectionsRes,
      copilotRes,
      evaluationRes,
    ];
    sourceKnown.value = Object.fromEntries(
      ["report", "trends", "sections", "copilot", "evaluation"].map(
        (key, index) => [
          key,
          responses[index].status === "fulfilled" &&
            validDataset(key, responses[index].value?.data?.data),
        ],
      ),
    );
    const report =
      reportRes.status === "fulfilled" ? reportRes.value?.data?.data || {} : {};
    const trends =
      trendsRes.status === "fulfilled" ? trendsRes.value?.data?.data || {} : {};
    const sections =
      sectionsRes.status === "fulfilled"
        ? sectionsRes.value?.data?.data || []
        : [];
    const copilot =
      copilotRes.status === "fulfilled"
        ? copilotRes.value?.data?.data || {}
        : {};
    const evaluation =
      evaluationRes.status === "fulfilled"
        ? evaluationRes.value?.data?.data || {}
        : {};

    const summary = report?.summary || {};
    const totalCourses = numeric(summary.totalCourses),
      activeCourses = numeric(summary.activeCourses);
    const hasAssignments =
      Array.isArray(report.courses) &&
      report.courses.some(
        (course) => known(course.assignments) && course.assignments > 0,
      );
    stats.value = {
      totalStudents: numeric(summary.totalStudents),
      activeRate:
        totalCourses > 0 && activeCourses != null
          ? Math.round((activeCourses / totalCourses) * 100)
          : null,
      completionRate: hasAssignments
        ? numeric(summary.assignmentCompletionRate)
        : null,
      riskCount: numeric(summary.riskStudents),
    };

    studentDetails.value = buildStudentRows(report);
    riskRoster.value = Array.isArray(report.riskStudents)
      ? report.riskStudents.map((item) => ({
          name: item.nickname || `#${item.userId}`,
          studyHours: item.riskFlags || "—",
          progress: null,
          lastActive: item.lastActiveAt || "—",
        }))
      : [];
    trendsPayload.value = {
      dates: Array.isArray(trends?.dates) ? trends.dates : [],
      submissions: Array.isArray(trends?.submissions) ? trends.submissions : [],
      graded: Array.isArray(trends?.graded) ? trends.graded : [],
      activities: Array.isArray(trends?.activities) ? trends.activities : [],
    };
    sectionStats.value = Array.isArray(sections) ? sections : [];
    copilotItems.value = Array.isArray(copilot?.items) ? copilot.items : [];
    evaluationData.value = {
      summary: evaluation?.summary || {},
      cohortComparison: evaluation?.cohortComparison || {},
      features: Array.isArray(evaluation?.features) ? evaluation.features : [],
      courses: Array.isArray(evaluation?.courses) ? evaluation.courses : [],
    };

    await nextTick();
    await initCharts();
    if (!current(scope) || request !== dashboardRequest) return;
    await updateCharts();
    applyChartTheme();

    dashboardPartialFailure.value = Object.values(sourceKnown.value).some(
      (value) => !value,
    );
    dashboardError.value = Object.values(sourceKnown.value).every(
      (value) => !value,
    );

    if (dashboardPartialFailure.value) {
      console.warn("[TeachAnalytics] partial data load", {
        report: reportRes.status,
        trends: trendsRes.status,
        sections: sectionsRes.status,
        copilot: copilotRes.status,
        evaluation: evaluationRes.status,
      });
    }
  } catch {
    if (!current(scope) || request !== dashboardRequest) return;
    dashboardError.value = true;
  } finally {
    if (current(scope) && request === dashboardRequest) loading.value = false;
  }
};

const updateCharts = async () => {
  if (disposed) return;
  const rawDates = Array.isArray(trendsPayload.value.dates)
    ? trendsPayload.value.dates
    : [];
  const dates = rawDates.map(formatShortDate);
  const submissions = normalizeTrendSeries(
    trendsPayload.value.submissions,
    dates.length,
  );
  const graded = normalizeTrendSeries(trendsPayload.value.graded, dates.length);
  const activities = normalizeTrendSeries(
    trendsPayload.value.activities,
    dates.length,
  );
  const completionSeries = submissions;
  const activeSeries = graded;

  if (trendChart) {
    trendChart.setOption({
      animation: !reduceMotion(),
      tooltip: {
        ...chartTooltipSurface(),
        trigger: "axis",
      },
      legend: {
        top: 6,
        left: "center",
        itemGap: 18,
        icon: "roundRect",
        data: [
          t("teachAnalyticsDashboard.analysis.heatmap.submission"),
          t("teachAnalyticsDashboard.analysis.heatmap.graded"),
        ],
      },
      grid: {
        left: 26,
        right: 16,
        top: 62,
        bottom: 48,
        containLabel: true,
      },
      xAxis: {
        type: "category",
        data: dates,
        boundaryGap: false,
        axisLabel: { margin: 14 },
      },
      yAxis: { type: "value", min: 0 },
      series: [
        {
          name: t("teachAnalyticsDashboard.analysis.heatmap.submission"),
          type: "line",
          smooth: true,
          data: completionSeries,
          areaStyle: { opacity: 0.22 },
          lineStyle: { width: 3, color: "#195d92" },
          itemStyle: { color: "#195d92" },
        },
        {
          name: t("teachAnalyticsDashboard.analysis.heatmap.graded"),
          type: "line",
          smooth: true,
          data: activeSeries,
          lineStyle: { width: 3, color: "#0e9fb0" },
          itemStyle: { color: "#0e9fb0" },
        },
      ],
    });
  }

  if (difficultyChart) {
    const buckets = { easy: 0, medium: 0, hard: 0 };
    sectionStats.value.forEach((item) => {
      const diff = numeric(item?.difficulty);
      if (diff == null) return;
      if (diff <= 2) {
        buckets.easy += 1;
      } else if (diff <= 4) {
        buckets.medium += 1;
      } else {
        buckets.hard += 1;
      }
    });
    difficultyChart.setOption({
      animation: !reduceMotion(),
      tooltip: {
        ...chartTooltipSurface(),
        trigger: "item",
      },
      legend: { orient: "vertical", left: "left" },
      series: [
        {
          type: "pie",
          radius: ["44%", "74%"],
          avoidLabelOverlap: false,
          itemStyle: {
            borderRadius: 12,
            borderColor: "#ffffff",
            borderWidth: 2,
          },
          label: { show: false },
          emphasis: { label: { show: true, fontSize: 14, fontWeight: "bold" } },
          data: [
            {
              value: buckets.easy,
              name: t("teachAnalyticsDashboard.analysis.difficulty.easy"),
              itemStyle: { color: "#1f8f6a" },
            },
            {
              value: buckets.medium,
              name: t("teachAnalyticsDashboard.analysis.difficulty.medium"),
              itemStyle: { color: "#0e9fb0" },
            },
            {
              value: buckets.hard,
              name: t("teachAnalyticsDashboard.analysis.difficulty.hard"),
              itemStyle: { color: "#d05363" },
            },
          ],
        },
      ],
    });
  }

  if (heatmapChart) {
    const metrics = [
      t("teachAnalyticsDashboard.analysis.heatmap.submission"),
      t("teachAnalyticsDashboard.analysis.heatmap.graded"),
      t("teachAnalyticsDashboard.analysis.heatmap.activity"),
    ];
    const heatData = [];
    dates.forEach((_, index) => {
      if (submissions[index] != null)
        heatData.push([index, 0, submissions[index]]);
      if (graded[index] != null) heatData.push([index, 1, graded[index]]);
      if (activities[index] != null)
        heatData.push([index, 2, activities[index]]);
    });
    const maxValue = Math.max(...heatData.map((item) => item[2]), 1);
    heatmapLegendMax.value = maxValue;

    heatmapChart.setOption(
      {
        animation: !reduceMotion(),
        tooltip: {
          ...chartTooltipSurface(),
          position: "top",
        },
        grid: { left: 64, right: 20, top: "12%", bottom: 30, height: "68%" },
        xAxis: {
          type: "category",
          data: dates,
          splitArea: { show: true },
          axisLabel: { margin: 12 },
        },
        yAxis: { type: "category", data: metrics, splitArea: { show: true } },
        visualMap: {
          type: "continuous",
          show: false,
          min: 0,
          max: maxValue,
          calculable: false,
          realtime: false,
          orient: "horizontal",
          left: "center",
          bottom: 8,
          itemWidth: 120,
          itemHeight: 10,
          text: [String(maxValue), "0"],
        },
        series: [
          {
            type: "heatmap",
            data: heatData,
            label: { show: false },
            emphasis: {
              itemStyle: {
                shadowBlur: 10,
                shadowColor: "rgba(17, 32, 51, 0.24)",
              },
            },
          },
        ],
      },
      true,
    );
  }
};

const exportExcel = async () => {
  if (!exportReady.value || exporting.value) return;
  const scope = epoch;
  exporting.value = true;
  try {
    const { start, end } = rangeSnapshot.value;
    const query = new URLSearchParams({ start, end });
    const response = await loadAuthenticatedBlob(
      `/api/export/analytics?${query}`,
    );

    if (!current(scope)) return;
    const url = window.URL.createObjectURL(new Blob([response.data]));
    const link = document.createElement("a");
    link.href = url;
    link.setAttribute(
      "download",
      `${t("teachAnalyticsDashboard.export.filenamePrefix")}_${start}_${end}.csv`,
    );
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.URL.revokeObjectURL(url);
  } catch (e) {
    if (!current(scope)) return;
    notify.error(
      e?.response?.data?.msg ||
        t("teachAnalyticsDashboard.messages.exportFailed"),
    );
  } finally {
    if (current(scope)) exporting.value = false;
  }
};

const exportPdf = () => {
  if (!pdfReady.value) {
    notify.warning(t("teachAnalyticsDashboard.contract.exportUnavailable"));
    return;
  }
  exportingPdf.value = true;
  try {
    exportCourseReportPdf({
      name: t("teachAnalyticsDashboard.hero.title"),
      teacher: "",
      stats: {
        totalStudents: stats.value.totalStudents,
        activeStudents: stats.value.activeStudents,
        avgProgress: stats.value.avgProgress,
        completionRate: textValue(stats.value.completionRate),
        avgScore: stats.value.avgScore,
      },
      sections: sectionStats.value.map((s) => ({
        title: s.title || s.sectionTitle,
        completion: numeric(s.completionRate ?? s.completion),
        avgTime: numeric(s.avgMinutes ?? s.avgTime),
      })),
    });
    notify.success(t("teachAnalyticsDashboard.messages.exportPdfSuccess"));
  } catch {
    notify.error(t("teachAnalyticsDashboard.messages.exportPdfFailed"));
  } finally {
    exportingPdf.value = false;
  }
};

const ensureNewCharts = async () => {
  await nextTick();
  const echarts = await ensureEcharts();
  if (disposed) return;
  if (heatmapExChart && heatmapExChart.getDom?.() !== heatmapExRef.value) {
    heatmapExChart.dispose();
    heatmapExChart = null;
  }
  if (heatmapExRef.value && !heatmapExChart)
    heatmapExChart = echarts.init(heatmapExRef.value);
  if (timelineChart && timelineChart.getDom?.() !== timelineChartRef.value) {
    timelineChart.dispose();
    timelineChart = null;
  }
  if (timelineChartRef.value && !timelineChart)
    timelineChart = echarts.init(timelineChartRef.value);
  if (funnelChart && funnelChart.getDom?.() !== funnelChartRef.value) {
    funnelChart.dispose();
    funnelChart = null;
  }
  if (funnelChartRef.value && !funnelChart)
    funnelChart = echarts.init(funnelChartRef.value);
};

const loadHeatmap = async () => {
  if (
    loadingHeatmap.value ||
    !current(epoch) ||
    !Number.isInteger(heatmapClassId.value) ||
    heatmapClassId.value <= 0
  )
    return;
  const scope = epoch,
    request = ++heatmapRequest;
  const params = { classId: heatmapClassId.value };
  if (heatmapCourseId.value) params.courseId = heatmapCourseId.value;
  loadingHeatmap.value = true;
  heatmapError.value = false;
  heatmapData.value = null;
  extensionScopes.value.heatmap = `${params.classId} / ${params.courseId ?? "—"}`;
  try {
    await ensureNewCharts();
    if (!current(scope) || request !== heatmapRequest) return;
    const { data } = await http.get("/api/stats/teacher/class-heatmap", {
      params,
      silentHttpError: true,
    });
    if (!current(scope) || request !== heatmapRequest) return;
    const d = data?.data;
    if (![d?.students, d?.sections, d?.matrix].every(Array.isArray))
      throw new Error("Invalid heatmap");
    heatmapData.value = d;
    const students = d.students || [];
    const sections = d.sections || [];
    const matrix = d.matrix || [];
    // convert to echarts heatmap series data: [sectionIdx, studentIdx, value]
    const seriesData = [];
    for (let si = 0; si < students.length; si++) {
      for (let ci = 0; ci < sections.length; ci++) {
        if (known(matrix[si]?.[ci])) seriesData.push([ci, si, matrix[si][ci]]);
      }
    }
    heatmapExChart?.setOption(
      {
        animation: !reduceMotion(),
        tooltip: {
          ...chartTooltipSurface(),
          position: "top",
          formatter: (p) =>
            `${students[p.data[1]]} · ${sections[p.data[0]]}: ${p.data[2]}%`,
        },
        grid: { left: 120, right: 20, top: 20, bottom: 60 },
        xAxis: {
          type: "category",
          data: sections,
          axisLabel: { rotate: 30, fontSize: 11 },
        },
        yAxis: {
          type: "category",
          data: students,
          axisLabel: { fontSize: 11 },
        },
        visualMap: {
          type: "continuous",
          show: false,
          min: 0,
          max: 100,
          calculable: false,
          realtime: false,
          orient: "horizontal",
          left: "center",
          bottom: 0,
          inRange: { color: ["#f0f9f0", "#22c55e"] },
        },
        series: [
          {
            type: "heatmap",
            data: seriesData,
            label: { show: sections.length <= 10, fontSize: 10 },
          },
        ],
      },
      true,
    );
    applyChartTheme();
  } catch {
    if (current(scope) && request === heatmapRequest) {
      heatmapError.value = true;
      heatmapData.value = null;
      heatmapExChart?.clear();
    }
  } finally {
    if (current(scope) && request === heatmapRequest)
      loadingHeatmap.value = false;
  }
};

const loadTimeline = async () => {
  if (
    loadingTimeline.value ||
    !current(epoch) ||
    !Number.isInteger(timelineStudentId.value) ||
    timelineStudentId.value <= 0
  )
    return;
  const scope = epoch,
    request = ++timelineRequest,
    params = { studentId: timelineStudentId.value, days: timelineDays.value };
  loadingTimeline.value = true;
  timelineError.value = false;
  timelineData.value = null;
  extensionScopes.value.timeline = `${params.studentId} / ${params.days}`;
  try {
    await ensureNewCharts();
    if (!current(scope) || request !== timelineRequest) return;
    const { data } = await http.get("/api/stats/teacher/student-timeline", {
      params,
      silentHttpError: true,
    });
    if (!current(scope) || request !== timelineRequest) return;
    const items = data?.data;
    if (!Array.isArray(items)) throw new Error("Invalid timeline");
    timelineData.value = items;
    const dates = items.map((i) => i.date);
    const minutes = items.map((i) => i.minutes);
    timelineChart?.setOption(
      {
        animation: !reduceMotion(),
        tooltip: {
          ...chartTooltipSurface(),
          trigger: "axis",
          formatter: (params) =>
            t("teachAnalyticsDashboard.extensionCharts.timeline.tooltip", {
              date: params[0].axisValue,
              minutes: params[0].value,
            }),
        },
        grid: { left: 60, right: 20, top: 20, bottom: 60 },
        xAxis: { type: "category", data: dates, axisLabel: { rotate: 30 } },
        yAxis: {
          type: "value",
          name: t("teachAnalyticsDashboard.extensionCharts.timeline.minutes"),
        },
        dataZoom: [{ type: "inside" }, { type: "slider", bottom: 5 }],
        series: [
          {
            type: "line",
            data: minutes,
            smooth: true,
            areaStyle: { opacity: 0.2 },
            lineStyle: { color: "#3b82f6" },
            itemStyle: { color: "#3b82f6" },
          },
        ],
      },
      true,
    );
    applyChartTheme();
  } catch {
    if (current(scope) && request === timelineRequest) {
      timelineError.value = true;
      timelineData.value = null;
      timelineChart?.clear();
    }
  } finally {
    if (current(scope) && request === timelineRequest)
      loadingTimeline.value = false;
  }
};

const loadFunnel = async () => {
  if (
    loadingFunnel.value ||
    !current(epoch) ||
    !Number.isInteger(funnelCourseId.value) ||
    funnelCourseId.value <= 0
  )
    return;
  const scope = epoch,
    request = ++funnelRequest,
    params = { courseId: funnelCourseId.value };
  loadingFunnel.value = true;
  funnelError.value = false;
  funnelData.value = null;
  extensionScopes.value.funnel = String(params.courseId);
  try {
    await ensureNewCharts();
    if (!current(scope) || request !== funnelRequest) return;
    const { data } = await http.get("/api/stats/teacher/completion-funnel", {
      params,
      silentHttpError: true,
    });
    if (!current(scope) || request !== funnelRequest) return;
    const items = data?.data;
    if (!Array.isArray(items)) throw new Error("Invalid funnel");
    funnelData.value = items;
    const seriesData = items
      .filter((item) => known(item.rate))
      .map((item) => ({
        name: item.sectionTitle,
        value: item.rate,
      }));
    funnelChart?.setOption(
      {
        animation: !reduceMotion(),
        tooltip: {
          ...chartTooltipSurface(),
          trigger: "item",
          formatter: "{b}: {c}%",
        },
        series: [
          {
            type: "funnel",
            left: "10%",
            width: "80%",
            label: { position: "inside", formatter: "{b}\n{c}%" },
            sort: "none",
            data: seriesData,
          },
        ],
      },
      true,
    );
    applyChartTheme();
  } catch {
    if (current(scope) && request === funnelRequest) {
      funnelError.value = true;
      funnelData.value = null;
      funnelChart?.clear();
    }
  } finally {
    if (current(scope) && request === funnelRequest)
      loadingFunnel.value = false;
  }
};

const initCharts = async () => {
  const echarts = await ensureEcharts();
  if (disposed) return;
  if (trendChart && trendChart.getDom?.() !== trendChartRef.value) {
    trendChart.dispose();
    trendChart = null;
  }
  if (trendChartRef.value && !trendChart) {
    trendChart = echarts.init(trendChartRef.value);
  }
  if (
    difficultyChart &&
    difficultyChart.getDom?.() !== difficultyChartRef.value
  ) {
    difficultyChart.dispose();
    difficultyChart = null;
  }
  if (difficultyChartRef.value && !difficultyChart) {
    difficultyChart = echarts.init(difficultyChartRef.value);
  }
  if (heatmapChart && heatmapChart.getDom?.() !== heatmapRef.value) {
    heatmapChart.dispose();
    heatmapChart = null;
  }
  if (heatmapRef.value && !heatmapChart) {
    heatmapChart = echarts.init(heatmapRef.value);
  }
};

const handleResize = () => {
  trendChart?.resize();
  difficultyChart?.resize();
  heatmapChart?.resize();
  heatmapExChart?.resize();
  timelineChart?.resize();
  funnelChart?.resize();
};

const handleTransparencyPreferenceChange = () => {
  void updateCharts();
};

let themeObserver;

const clearCharts = () => {
  [
    trendChart,
    difficultyChart,
    heatmapChart,
    heatmapExChart,
    timelineChart,
    funnelChart,
  ].forEach((chart) => chart?.clear());
};

watch(
  () => [
    auth.accountRevision,
    auth.profile?.id,
    auth.profile?.role,
    auth.isAuthenticated,
  ],
  () => {
    epoch++;
    dashboardRequest++;
    heatmapRequest++;
    timelineRequest++;
    funnelRequest++;
    stats.value = {};
    studentDetails.value = [];
    riskRoster.value = [];
    sectionStats.value = [];
    copilotItems.value = [];
    evaluationData.value = {};
    trendsPayload.value = {
      dates: [],
      submissions: [],
      graded: [],
      activities: [],
    };
    sourceKnown.value = {
      report: false,
      trends: false,
      sections: false,
      copilot: false,
      evaluation: false,
    };
    heatmapClassId.value = null;
    heatmapCourseId.value = null;
    timelineStudentId.value = null;
    funnelCourseId.value = null;
    heatmapData.value = timelineData.value = funnelData.value = null;
    loadingHeatmap.value =
      loadingTimeline.value =
      loadingFunnel.value =
      loading.value =
      exporting.value =
        false;
    heatmapError.value = timelineError.value = funnelError.value = false;
    dashboardError.value = !auth.isAuthenticated;
    clearCharts();
    if (auth.isAuthenticated) void loadDashboard();
  },
  { flush: "sync" },
);

watch(
  [heatmapClassId, heatmapCourseId],
  () => {
    heatmapRequest++;
    heatmapData.value = null;
    heatmapError.value = false;
    loadingHeatmap.value = false;
    heatmapExChart?.clear();
  },
  { flush: "sync" },
);

watch(
  [timelineStudentId, timelineDays],
  () => {
    timelineRequest++;
    timelineData.value = null;
    timelineError.value = false;
    loadingTimeline.value = false;
    timelineChart?.clear();
  },
  { flush: "sync" },
);

watch(
  funnelCourseId,
  () => {
    funnelRequest++;
    funnelData.value = null;
    funnelError.value = false;
    loadingFunnel.value = false;
    funnelChart?.clear();
  },
  { flush: "sync" },
);

onMounted(() => {
  themeObserver = new MutationObserver(applyChartTheme);
  themeObserver.observe(document.documentElement, {
    attributes: true,
    attributeFilter: ["data-theme"],
  });
  if (auth.isAuthenticated) void loadDashboard();
  window.addEventListener("resize", handleResize);
  getTransparencyMediaQuery()?.addEventListener?.(
    "change",
    handleTransparencyPreferenceChange,
  );
});

onUnmounted(() => {
  themeObserver?.disconnect();
  disposed = true;
  epoch++;
  dashboardRequest++;
  heatmapRequest++;
  timelineRequest++;
  funnelRequest++;
  window.removeEventListener("resize", handleResize);
  transparencyMediaQuery?.removeEventListener?.(
    "change",
    handleTransparencyPreferenceChange,
  );
  transparencyMediaQuery = null;
  trendChart?.dispose();
  difficultyChart?.dispose();
  heatmapChart?.dispose();
  heatmapExChart?.dispose();
  timelineChart?.dispose();
  funnelChart?.dispose();
  trendChart = null;
  difficultyChart = null;
  heatmapChart = null;
  heatmapExChart = null;
  timelineChart = null;
  funnelChart = null;
});

  return {
    t,
    router,
    auth,
    epoch,
    dashboardRequest,
    disposed,
    heatmapRequest,
    timelineRequest,
    funnelRequest,
    current,
    known,
    numeric,
    textValue,
    validDataset,
    sourceKnown,
    heatmapData,
    timelineData,
    funnelData,
    heatmapError,
    timelineError,
    funnelError,
    rangeSnapshot,
    exportReady,
    pdfReady,
    period,
    loading,
    dashboardError,
    dashboardPartialFailure,
    exporting,
    exportingPdf,
    stats,
    studentDetails,
    riskRoster,
    trendsPayload,
    sectionStats,
    copilotItems,
    evaluationData,
    trendChartRef,
    difficultyChartRef,
    heatmapRef,
    heatmapLegendMax,
    heatmapExRef,
    timelineChartRef,
    funnelChartRef,
    heatmapClassId,
    heatmapCourseId,
    timelineStudentId,
    timelineDays,
    funnelCourseId,
    loadingHeatmap,
    loadingTimeline,
    loadingFunnel,
    heatmapExChart,
    timelineChart,
    funnelChart,
    trendChart,
    difficultyChart,
    heatmapChart,
    echartsLib,
    transparencyMediaQuery,
    reducedTransparencyQuery,
    getTransparencyMediaQuery,
    prefersReducedTransparency,
    chartTooltipSurface,
    reduceMotion,
    applyChartTheme,
    extensionScopes,
    dataTables,
    PERIOD_OPTIONS,
    setPeriod,
    riskRows,
    stableRows,
    difficultSections,
    evaluationSummary,
    evaluationComparison,
    evaluationFeatures,
    evaluationCourses,
    hasTrendChartData,
    hasSectionChartData,
    openEvidence,
    difficultyLabel,
    difficultyPercent,
    formatPercent,
    formatHours,
    formatSigned,
    featureLabel,
    eventLabel,
    focusNotes,
    ensureEcharts,
    resolveRange,
    formatShortDate,
    normalizeTrendSeries,
    buildStudentRows,
    loadDashboard,
    updateCharts,
    exportExcel,
    exportPdf,
    ensureNewCharts,
    loadHeatmap,
    loadTimeline,
    loadFunnel,
    initCharts,
    handleResize,
    handleTransparencyPreferenceChange,
    themeObserver,
    clearCharts,
  };
}
