import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { Flame, Timer, Target, Award, Sun, TrendingUp } from "lucide-vue-next";
import http from "@/api/http";
import { useAuthStore } from "@/store/auth";
import notify from "@/utils/notify";
import {
  downloadBlob,
  resolveFilenameFromDisposition,
} from "@/utils/reportExport";
import {
  exportAnalyticsCSV,
  exportStudentAnalyticsCSV,
} from "@/api/featureApi";
import { exportStudentReportPdf } from "@/utils/pdfExport";

export const ANALYTICS_CONTEXT_KEY = Symbol("AnalyticsContext");

export function useAnalyticsWorkspace() {
const selectedCourseId = ref(null);

const myStats = ref(null);

const analyticsLoading = ref(true);

const { t, tm } = useI18n();

const auth = useAuthStore();

let accountEpoch = 0;

let overviewEpoch = 0;

let radarEpoch = 0;

const analyticsError = ref(false);

const radarError = ref(false);

const leaderboardError = ref(false);

const currentAccount = (epoch) => epoch === accountEpoch;

const numeric = (value) =>
  value !== null &&
  value !== undefined &&
  value !== "" &&
  typeof value !== "boolean" &&
  Number.isFinite(Number(value))
    ? Number(value)
    : null;

const validProgress = (value) => {
  const number = numeric(value);
  return number !== null && number >= 0 && number <= 100 ? number : null;
};

const unknown = () => t("analyticsPage.workspace.progressUnknown");

const exportReportLoading = ref(false);

const exportCsvLoading = ref(false);

const handleExportReport = async () => {
  const epoch = accountEpoch;
  exportReportLoading.value = true;
  try {
    const response = await http.get("/api/export/student/report", {
      responseType: "blob",
    });
    if (!currentAccount(epoch)) return;
    downloadBlob(
      response.data,
      resolveFilenameFromDisposition(
        response.headers?.["content-disposition"],
        "student_report.docx",
      ),
    );
    notify.success(t("analyticsPage.export.success"));
  } catch (e) {
    if (!currentAccount(epoch)) return;
    console.error("[Analytics] export report failed", e);
    notify.error(t("analyticsPage.export.failed"));
  } finally {
    if (currentAccount(epoch)) exportReportLoading.value = false;
  }
};

const handleExportCSV = async () => {
  const epoch = accountEpoch;
  exportCsvLoading.value = true;
  try {
    const response = auth.isStudent
      ? await exportStudentAnalyticsCSV()
      : await exportAnalyticsCSV();
    if (!currentAccount(epoch)) return;
    const fallbackName = auth.isStudent
      ? `student_analytics_${new Date().toISOString().slice(0, 10)}.csv`
      : `analytics_${new Date().toISOString().slice(0, 10)}.csv`;
    const filename = resolveFilenameFromDisposition(
      response.headers?.["content-disposition"],
      fallbackName,
    );
    downloadBlob(response.data, filename);
    notify.success(t("analyticsPage.export.success"));
  } catch (e) {
    if (!currentAccount(epoch)) return;
    console.error("[Analytics] export CSV failed", e);
    notify.error(t("analyticsPage.export.failed"));
  } finally {
    if (currentAccount(epoch)) exportCsvLoading.value = false;
  }
};

const handleExportPdf = () => {
  const stats = myStats.value;
  if (!stats) {
    notify.warning(t("analyticsPage.export.empty"));
    return;
  }
  exportStudentReportPdf({
    name:
      auth.profile?.nickname ||
      auth.profile?.username ||
      t("analyticsPage.export.defaultStudentName"),
    studentId: auth.profile?.id || "-",
    stats: {
      totalCourses: numeric(stats.enrolled) ?? "N/A",
      // /stats/my.finished counts sections, so it cannot supply completed courses.
      completed: "N/A",
      inProgress: "N/A",
      totalMinutes:
        numeric(stats.hours) === null ? "N/A" : Math.round(stats.hours * 60),
      avgProgress: validProgress(stats.averageProgress) ?? "N/A",
    },
  });
};

const getStatLabel = (key) => {
  const labels = {
    activeCourses: t("analyticsPage.stats.activeCourses"),
    hours: t("analyticsPage.stats.hours"),
    avgProgress: t("analyticsPage.stats.avgProgress"),
    peerAverage: t("analyticsPage.stats.peerAverage"),
  };
  return labels[key] || key;
};

const overviewStats = ref([
  {
    key: "activeCourses",
    icon: Flame,
    value: "--",
    gradient:
      "linear-gradient(135deg, var(--color-warning), var(--color-danger))",
  },
  {
    key: "hours",
    icon: Timer,
    value: "--",
    gradient:
      "linear-gradient(135deg, var(--color-primary), var(--color-secondary))",
  },
  {
    key: "avgProgress",
    icon: Target,
    value: "--",
    gradient:
      "linear-gradient(135deg, var(--color-success), var(--color-info))",
  },
]);

const analyticsRailItems = computed(() =>
  overviewStats.value.map((stat, index) => ({
    label: getStatLabel(stat.key),
    value: analyticsLoading.value ? "--" : stat.value,
    hint: analyticsLoading.value
      ? t("analyticsPage.messages.loading")
      : getStatDescription(stat.key),
    tone:
      index === 0
        ? "accent"
        : index === 1
          ? "warning"
          : index === 2
            ? "success"
            : "accent",
    icon: stat.icon,
  })),
);

const timeDistribution = ref([]);

const courseProgress = ref([]);

const heatmapSeries = ref([]);

const knowledgeProfile = ref(null);

const leaderboardEntries = ref([]);

const currentLeaderboardUser = ref(null);

const radarLoading = ref(false);

const hasTrendActivity = computed(() =>
  timeDistribution.value.some(
    (item) => item.value !== null || item.cohortValue !== null,
  ),
);

const hasHeatmapActivity = computed(() =>
  heatmapCells.value.some((item) => Number(item?.count || 0) > 0),
);

const hasCourseProgressSignal = computed(() =>
  courseProgress.value.some((item) => Number(item?.progress || 0) > 0),
);

const peakDay = computed(() => {
  const known = timeDistribution.value.filter(
    (item) => item.value !== null && item.value > 0,
  );
  if (!known.length) return "-";
  const max = known.reduce((a, b) => (a.value > b.value ? a : b));
  return max.label;
});

const averageTrend = (field) => {
  const values = timeDistribution.value
    .map((item) => item[field])
    .filter((value) => value !== null);
  return values.length
    ? `${Math.round(values.reduce((sum, value) => sum + value, 0) / values.length)}%`
    : unknown();
};

const cohortProgressText = computed(() => averageTrend("cohortValue"));

const strongestCourse = computed(() => {
  if (!hasCourseProgressSignal.value) {
    return null;
  }
  return courseProgress.value
    .filter((item) => item.progress !== null)
    .reduce((best, item) => (item.progress > best.progress ? item : best));
});

const attentionCourse = computed(() => {
  if (!hasCourseProgressSignal.value) {
    return null;
  }
  return courseProgress.value
    .filter((item) => item.progress !== null)
    .reduce((lowest, item) =>
      item.progress < lowest.progress ? item : lowest,
    );
});

const selectedCourseName = computed(() => {
  const selected = courseProgress.value.find(
    (item) => item.id === selectedCourseId.value,
  );
  return selected?.name || t("analyticsPage.workspace.coursePlaceholder");
});

const selectedCourseProgress = computed(() => {
  return (
    courseProgress.value.find((item) => item.id === selectedCourseId.value) ||
    null
  );
});

const formatCourseProgress = (progress) => {
  const value = validProgress(progress);
  return value === null ? unknown() : `${value}%`;
};

const selectedCourseRoute = computed(() =>
  selectedCourseId.value ? `/course/${selectedCourseId.value}` : "/courses",
);

const selectedCoursePathRoute = computed(() =>
  selectedCourseId.value
    ? {
        path: "/learning-path",
        query: { courseId: String(selectedCourseId.value) },
      }
    : "/learning-path",
);

const analyticsCourseHint = computed(() => {
  if (!selectedCourseProgress.value?.name) {
    return t("analyticsPage.workspace.coursePlaceholder");
  }
  return `${t("analyticsPage.workspace.courseProgress", {
    value: formatCourseProgress(selectedCourseProgress.value.progress),
  })} · ${t("analyticsPage.workspace.currentCoursePeer", {
    value: cohortProgressText.value,
  })}`;
});

const weakestMastery = computed(() => {
  if (!masteryRows.value.length) {
    return null;
  }
  const known = masteryRows.value.filter((item) => item.mine !== null);
  if (!known.length) return null;
  return known.reduce((lowest, item) =>
    item.mine < lowest.mine ? item : lowest,
  );
});

const adviceItems = computed(
  () => tm("analyticsPage.workspace.adviceItems") || [],
);

const diagnosticSignals = computed(() => {
  const items = [];

  if (selectedCourseProgress.value?.name) {
    items.push({
      label: t("analyticsPage.workspace.selectedCourseProgress"),
      value: formatCourseProgress(selectedCourseProgress.value.progress),
      description: t(
        "analyticsPage.workspace.selectedCourseProgressDescription",
        {
          course: selectedCourseProgress.value.name,
        },
      ),
    });
  }

  if (hasTrendActivity.value && peakDay.value !== "-") {
    items.push({
      label: t("analyticsPage.cards.bestDay"),
      value: peakDay.value,
      description: t("analyticsPage.workspace.signalBestDayDescription"),
    });
  }

  if (hasTrendActivity.value) {
    items.push({
      label: t("analyticsPage.cards.peerAverage"),
      value: cohortProgressText.value,
      description: t("analyticsPage.workspace.signalPeerAverageDescription"),
    });
  }

  if (strongestCourse.value?.name) {
    items.push({
      label: t("analyticsPage.workspace.strongestCourse"),
      value: strongestCourse.value.name,
      description: t(
        "analyticsPage.workspace.signalStrongestCourseDescription",
        {
          value: strongestCourse.value.progress,
        },
      ),
    });
  }

  if (attentionCourse.value?.name) {
    items.push({
      label: t("analyticsPage.workspace.attentionCourse"),
      value: attentionCourse.value.name,
      description: t(
        "analyticsPage.workspace.signalAttentionCourseDescription",
        {
          value: attentionCourse.value.progress,
        },
      ),
    });
  }

  return items;
});

const currentRiskSignals = computed(() => diagnosticSignals.value.slice(0, 3));

const nextActionTitle = computed(() => {
  if (weakestMastery.value?.label) {
    return t("analyticsPage.workspace.nextActionFocusTitle", {
      label: weakestMastery.value.label,
    });
  }
  return t("analyticsPage.workspace.nextActionStableTitle");
});

const nextActionDescription = computed(() => {
  if (attentionCourse.value?.name) {
    return t("analyticsPage.workspace.nextActionAttentionDescription", {
      course: attentionCourse.value.name,
    });
  }
  return t("analyticsPage.workspace.nextActionStableDescription");
});

const actionItems = computed(() => {
  if (!courseProgress.value.length) {
    return [];
  }
  const items = [...adviceItems.value];
  if (weakestMastery.value?.label) {
    items.unshift(
      t("analyticsPage.workspace.actionFocusWeakest", {
        course: selectedCourseName.value,
        label: weakestMastery.value.label,
      }),
    );
  }
  return items.slice(0, 4);
});

const heatmapCells = computed(() => {
  const sorted = [...heatmapSeries.value]
    .filter((item) => item?.date)
    .sort((a, b) => String(a.date).localeCompare(String(b.date)))
    .slice(-28);
  const maxCount = Math.max(
    ...sorted.map((item) => Number(item?.count) || 0),
    1,
  );

  return sorted.map((item) => {
    const count = Number(item?.count) || 0;
    const ratio = count / maxCount;
    let level = 0;
    if (ratio >= 0.8) level = 4;
    else if (ratio >= 0.55) level = 3;
    else if (ratio >= 0.3) level = 2;
    else if (ratio > 0) level = 1;

    return {
      id: item.date,
      label: String(item.date).slice(5),
      count,
      level,
    };
  });
});

const masteryRows = computed(() => {
  const labels = knowledgeProfile.value?.labels || [];
  const mine = knowledgeProfile.value?.userData || [];
  const average = knowledgeProfile.value?.avgData || [];
  return labels.map((label, index) => ({
    label,
    mine: validProgress(mine[index]),
    average: validProgress(average[index]),
  }));
});

const hasMasteryActivity = computed(() =>
  masteryRows.value.some((item) => item.mine !== null || item.average !== null),
);

const formatRank = (value) => {
  const rank = numeric(value);
  return rank !== null && Number.isInteger(rank) && rank > 0
    ? `#${rank}`
    : "--";
};

const leaderboardRows = computed(() => {
  return (leaderboardEntries.value || []).slice(0, 5).map((item, index) => ({
    rank: numeric(item?.rank),
    name:
      String(item?.username || "").trim() ||
      t("analyticsPage.workspace.anonymousUser", { rank: index + 1 }),
    score: formatCourseProgress(item?.value),
  }));
});

const buildCourseProgress = (enrollments) =>
  (Array.isArray(enrollments) ? enrollments : []).map((item) => ({
    id: item.id,
    name: item.title,
    // Learning-path node completion is a different metric from course sections.
    progress: validProgress(item.progress),
  }));

const getProgressColor = (progress) => {
  if (validProgress(progress) === null) return "var(--color-secondary)";
  if (progress >= 80)
    return "linear-gradient(90deg, var(--color-success), var(--color-info))";
  if (progress >= 60)
    return "linear-gradient(90deg, var(--color-primary), var(--color-secondary))";
  if (progress >= 40)
    return "linear-gradient(90deg, var(--color-warning), var(--color-accent))";
  return "linear-gradient(90deg, var(--color-danger), rgba(var(--color-danger-rgb), 0.75))";
};

const getStatDescription = (label) => {
  const descriptionMap = {
    activeCourses: t("analyticsPage.stats.activeCoursesHint"),
    hours: t("analyticsPage.stats.hoursHint"),
    avgProgress: t("analyticsPage.stats.avgProgressHint"),
    peerAverage: t("analyticsPage.stats.peerAverageHint"),
  };
  return descriptionMap[label] || t("analyticsPage.hero.kicker");
};

const selectCourse = (courseId) => {
  if (selectedCourseId.value === courseId) {
    return;
  }
  selectedCourseId.value = courseId;
};

const loadKnowledgeRadar = async (courseId = selectedCourseId.value) => {
  const request = ++radarEpoch;
  const epoch = accountEpoch;
  radarError.value = false;
  if (!courseId) {
    knowledgeProfile.value = null;
    radarLoading.value = false;
    return;
  }
  radarLoading.value = true;
  knowledgeProfile.value = null;
  try {
    const { data } = await http.get("/api/stats/knowledge-radar", {
      params: courseId ? { courseId } : {},
    });
    if (!currentAccount(epoch) || request !== radarEpoch) return;
    if (data?.code > 0) throw new Error("Radar request rejected");
    knowledgeProfile.value = data?.data || null;
  } catch (err) {
    if (!currentAccount(epoch) || request !== radarEpoch) return;
    radarError.value = true;
    console.warn("[Analytics] load radar failed", err);
    knowledgeProfile.value = null;
  } finally {
    if (currentAccount(epoch) && request === radarEpoch)
      radarLoading.value = false;
  }
};

const loadLeaderboard = async () => {
  const epoch = accountEpoch;
  leaderboardError.value = false;
  try {
    const { data } = await http.get("/api/leaderboard/global", {
      params: { metric: "progress" },
    });
    if (!currentAccount(epoch)) return;
    if (data?.code > 0) throw new Error("Leaderboard request rejected");
    leaderboardEntries.value = data?.data?.rankings || [];
    currentLeaderboardUser.value = data?.data?.currentUser || null;
  } catch (err) {
    if (!currentAccount(epoch)) return;
    leaderboardError.value = true;
    console.warn("[Analytics] load leaderboard failed", err);
    leaderboardEntries.value = [];
    currentLeaderboardUser.value = null;
  }
};

const loadOverviewStats = async () => {
  const epoch = accountEpoch;
  const request = ++overviewEpoch;
  analyticsError.value = false;
  analyticsLoading.value = true;
  try {
    const [statsRes, trendsRes, enrollmentsRes, heatmapRes] =
      await Promise.allSettled([
        http.get("/api/stats/my", { silentHttpError: true }),
        http.get("/api/stats/trends/weekly", { silentHttpError: true }),
        http.get("/api/enrollments", { silentHttpError: true }),
        http.get("/api/stats/heatmap", { silentHttpError: true }),
      ]);

    if (!currentAccount(epoch) || request !== overviewEpoch) return;
    analyticsError.value = [
      statsRes,
      trendsRes,
      enrollmentsRes,
      heatmapRes,
    ].some(
      (result) => result.status === "rejected" || result.value?.data?.code > 0,
    );
    if (
      statsRes.status === "fulfilled" &&
      !statsRes.value.data.code &&
      statsRes.value.data.data
    ) {
      myStats.value = statsRes.value.data.data;
      overviewStats.value = [
        {
          key: "activeCourses",
          icon: Flame,
          value: numeric(statsRes.value.data.data.enrolled) ?? "--",
          gradient:
            "linear-gradient(135deg, var(--color-warning), var(--color-danger))",
        },
        {
          key: "hours",
          icon: Timer,
          value: formatHours(statsRes.value.data.data.hours),
          gradient:
            "linear-gradient(135deg, var(--color-primary), var(--color-secondary))",
        },
        {
          key: "avgProgress",
          icon: Target,
          value: formatCourseProgress(statsRes.value.data.data.averageProgress),
          gradient:
            "linear-gradient(135deg, var(--color-success), var(--color-info))",
        },
      ];
    }

    if (
      trendsRes.status === "fulfilled" &&
      !trendsRes.value.data.code &&
      trendsRes.value.data.data
    ) {
      const trendData = trendsRes.value.data.data;
      const personalProgress = Array.isArray(trendData.personalProgress)
        ? trendData.personalProgress
        : [];
      const cohortProgress = Array.isArray(trendData.cohortProgress)
        ? trendData.cohortProgress
        : [];
      const labels = trendData.dates || [];
      const resolvedProgress = personalProgress.map((value) =>
        validProgress(value),
      );
      const resolvedCohort = cohortProgress.map((value) =>
        validProgress(value),
      );
      const maxValue = Math.max(
        ...resolvedProgress.filter((value) => value !== null),
        1,
      );
      timeDistribution.value = labels.map((date, index) => ({
        label: date?.slice(5) || `D${index + 1}`,
        value: resolvedProgress[index] ?? null,
        cohortValue: resolvedCohort[index] ?? null,
        percentage: Math.max(
          0,
          Math.round(((resolvedProgress[index] || 0) / maxValue) * 100),
        ),
      }));
    }

    if (
      enrollmentsRes.status === "fulfilled" &&
      !enrollmentsRes.value.data.code
    ) {
      const enrolledCourses = enrollmentsRes.value.data.data || [];
      courseProgress.value = buildCourseProgress(enrolledCourses);
      if (
        courseProgress.value.length &&
        !courseProgress.value.some((item) => item.id === selectedCourseId.value)
      ) {
        selectedCourseId.value = courseProgress.value[0].id;
      }
    }

    if (heatmapRes.status === "fulfilled" && !heatmapRes.value.data.code) {
      heatmapSeries.value = heatmapRes.value.data.data?.data || [];
    }
  } catch (err) {
    if (!currentAccount(epoch) || request !== overviewEpoch) return;
    analyticsError.value = true;
    console.warn("[Analytics] load failed", err);
    console.warn("[Analytics] overview fallback rendered", err);
  } finally {
    if (currentAccount(epoch) && request === overviewEpoch)
      analyticsLoading.value = false;
  }
};

const formatHours = (hours) => {
  const value = numeric(hours);
  if (value === null || value < 0) return unknown();
  if (value === 0) return "0h";
  return `${value.toFixed(value >= 10 ? 0 : 1)}h`;
};

const resetAndLoad = () => {
  accountEpoch += 1;
  radarEpoch += 1;
  selectedCourseId.value = null;
  myStats.value = null;
  overviewStats.value = overviewStats.value.map((item) => ({
    ...item,
    value: "--",
  }));
  timeDistribution.value = [];
  courseProgress.value = [];
  heatmapSeries.value = [];
  knowledgeProfile.value = null;
  leaderboardEntries.value = [];
  currentLeaderboardUser.value = null;
  analyticsError.value = false;
  radarError.value = false;
  leaderboardError.value = false;
  exportReportLoading.value = false;
  exportCsvLoading.value = false;
  if (!auth.profile?.id) {
    analyticsLoading.value = false;
    return;
  }
  void loadOverviewStats();
  void loadLeaderboard();
};

watch(() => [auth.accountRevision, auth.profile?.id], resetAndLoad, {
  immediate: true,
  flush: "sync",
});

onBeforeUnmount(() => {
  accountEpoch += 1;
  radarEpoch += 1;
  overviewEpoch += 1;
});

watch(
  selectedCourseId,
  (courseId, previousCourseId) => {
    if (courseId === previousCourseId) {
      return;
    }
    void loadKnowledgeRadar(courseId);
  },
  { immediate: true },
);

  return {
    selectedCourseId,
    analyticsLoading,
    t,
    auth,
    analyticsError,
    radarError,
    leaderboardError,
    exportReportLoading,
    exportCsvLoading,
    handleExportReport,
    handleExportCSV,
    handleExportPdf,
    analyticsRailItems,
    timeDistribution,
    courseProgress,
    currentLeaderboardUser,
    radarLoading,
    hasTrendActivity,
    hasHeatmapActivity,
    peakDay,
    cohortProgressText,
    attentionCourse,
    selectedCourseName,
    selectedCourseProgress,
    formatCourseProgress,
    selectedCourseRoute,
    selectedCoursePathRoute,
    analyticsCourseHint,
    weakestMastery,
    currentRiskSignals,
    nextActionTitle,
    nextActionDescription,
    actionItems,
    heatmapCells,
    masteryRows,
    hasMasteryActivity,
    formatRank,
    leaderboardRows,
    getProgressColor,
    selectCourse,
    resetAndLoad,
  };
}
