import { ref, computed, onBeforeUnmount, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useRouter } from "vue-router";
import { useAuthStore } from "../../store/auth";
import http from "../../api/http";
import dayjs from "dayjs";
import { useTheme } from "../../hooks/useTheme";
import {
  Calendar,
  Trophy,
  Settings,
  Timer,
  BookOpen,
  FileText,
  TrendingUp,
  BarChart3,
  RefreshCw,
  AlertTriangle,
  Clock,
  CheckSquare,
  Check,
  Pencil,
  Menu as MenuIcon,
  Bot,
  Bell,
  ToggleLeft,
} from "lucide-vue-next";

export function useMeProfile() {
const router = useRouter();

const auth = useAuthStore();

const { t } = useI18n();

const { isDark, toggleTheme } = useTheme();

const numeric = (value) =>
  value === null ||
  value === undefined ||
  value === "" ||
  typeof value === "boolean" ||
  !Number.isFinite(Number(value)) ||
  Number(value) < 0
    ? null
    : Number(value);

const displayNumber = (value) => numeric(value) ?? "--";

const loading = ref(false),
  refreshError = ref(false),
  refreshUncertain = ref(false),
  logoutError = ref(false),
  loggingOut = ref(false);

let requestEpoch = 0,
  disposed = false;

const current = (account, request) =>
  !disposed &&
  account === accountEpoch &&
  (request === undefined || request === requestEpoch);

const displayName = computed(
  () =>
    auth.profile?.nickname || auth.profile?.username || t("common.roles.user"),
);

const roleLabel = computed(() => {
  const roles = {
    STUDENT: t("me.roles.student"),
    TEACHER: t("me.roles.teacher"),
    ADMIN: t("me.roles.admin"),
  };
  return roles[auth.profile?.role] || t("me.roles.unknown");
});

const joinedDays = computed(() => {
  const created = auth.profile?.createdAt;
  return created && dayjs(created).isValid() && !dayjs(created).isAfter(dayjs())
    ? dayjs().diff(dayjs(created), "day")
    : null;
});

const profile = ref(null);

const refreshing = ref(false);

const recentAssignments = ref([]);

const weeklyData = ref([]);

const hasLoaded = ref(false);

const profileLoaded = ref(false);

const statsLoaded = ref(false);

const assignmentsLoaded = ref(false);

const loadError = ref(false);

const showSettings = ref(false);

let accountEpoch = 0;

const overviewStats = computed(() => [
  {
    icon: Timer,
    value: t("me.desk.overview.values.studyHours", {
      hours: displayNumber(stats.value.studyHours),
    }),
    label: t("me.desk.overview.labels.studyHours"),
    hint: t("me.desk.overview.hints.studyHours"),
    gradient: "var(--gradient-card-1)",
  },
  {
    icon: BookOpen,
    value: displayNumber(stats.value.courses),
    label: t("me.desk.overview.labels.courses"),
    hint: t("me.desk.overview.hints.courses"),
    gradient: "var(--gradient-card-2)",
  },
  {
    icon: FileText,
    value: displayNumber(stats.value.assignments),
    label: t("me.desk.overview.labels.assignments"),
    hint: t("me.desk.overview.hints.assignments"),
    gradient: "var(--gradient-card-6)",
  },
  {
    icon: Trophy,
    value: displayNumber(stats.value.streak),
    label: t("me.desk.overview.labels.streak"),
    hint: t("me.desk.overview.hints.streak"),
    gradient: "var(--gradient-card-7)",
  },
]);

const emptyStats = () => ({
  studyHours: null,
  courses: null,
  assignments: null,
  streak: null,
});

const stats = ref(emptyStats());

const maxHours = computed(() =>
  Math.max(...weeklyData.value.map((d) => d.hours ?? 0), 1),
);

const totalHours = computed(() =>
  weeklyData.value.length && weeklyData.value.every((d) => d.hours !== null)
    ? weeklyData.value.reduce((sum, d) => sum + d.hours, 0).toFixed(1)
    : "--",
);

const weeklyHasSignal = computed(() =>
  weeklyData.value.some((item) => item.hours !== null),
);

const focusTags = computed(() =>
  normalizeList(
    profile.value?.topCourseTags || profile.value?.preferredTags,
  ).slice(0, 6),
);

const weakTopics = computed(() =>
  normalizeList(profile.value?.weakTopics).slice(0, 6),
);

const riskFlags = computed(() => normalizeList(profile.value?.riskFlags));

const learningStyleLabel = computed(() =>
  formatLearningStyle(profile.value?.learningStyle),
);

const joinedDaysLabel = computed(() => {
  if (joinedDays.value === null) {
    return t("me.desk.meta.joinedPending");
  }
  return t("me.desk.meta.joinedDays", { days: joinedDays.value });
});

const streakDaysLabel = computed(() => {
  if (!profileLoaded.value || numeric(profile.value?.streakDays) === null) {
    return t("me.desk.meta.streakPending");
  }
  return t("me.desk.meta.streakDays", {
    days: displayNumber(profile.value?.streakDays),
  });
});

const pageWarningVisible = computed(
  () =>
    hasLoaded.value &&
    (loadError.value ||
      !profileLoaded.value ||
      (auth.isStudent && (!statsLoaded.value || !assignmentsLoaded.value))),
);

const formatDate = (date) =>
  date && dayjs(date).isValid() ? dayjs(date).format("MM/DD") : "--";

const normalizeList = (value) => {
  if (!value) return [];
  if (Array.isArray(value)) {
    return value.map((item) => String(item || "").trim()).filter(Boolean);
  }
  const raw = String(value).trim();
  if (!raw || raw === "[]" || raw === "{}") {
    return [];
  }
  try {
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed)
      ? parsed.map((item) => String(item || "").trim()).filter(Boolean)
      : [];
  } catch {
    return raw
      .split(/[,\n]/)
      .map((item) => item.trim())
      .filter(Boolean);
  }
};

const formatRatio = (value) => {
  const number = numeric(value);
  return number !== null && number <= 100 ? `${number.toFixed(1)}%` : "--";
};

const formatLearningStyle = (value) => {
  const style = String(value || "")
    .trim()
    .toLowerCase();
  const keyMap = {
    visual: "visual",
    auditory: "auditory",
    reading: "reading",
    kinesthetic: "kinesthetic",
    mixed: "mixed",
  };
  const matchedKey = keyMap[style];
  return matchedKey
    ? t(`me.desk.profile.learningStyleLabels.${matchedKey}`)
    : t("me.desk.profile.fields.unanalyzed");
};

const buildWeeklyHours = (dashboard) => {
  if (
    !Array.isArray(dashboard?.studyDates) ||
    !Array.isArray(dashboard?.studyHours)
  )
    return [];
  return dashboard.studyDates.slice(-7).map((date, index) => ({
    date,
    label: formatDate(date),
    hours:
      !date || !dayjs(date).isValid()
        ? null
        : numeric(
            dashboard.studyHours[
              dashboard.studyDates.length > 7
                ? dashboard.studyDates.length - 7 + index
                : index
            ],
          ),
  }));
};

const getStatusClass = (item) => {
  if (item.graded) return "status-graded";
  if (item.submitted) return "status-submitted";
  return "status-pending";
};

const changeTheme = (value) => {
  if (Boolean(value) !== isDark.value) toggleTheme();
};

const handleLogout = async () => {
  if (loggingOut.value) return;
  const account = accountEpoch;
  loggingOut.value = true;
  logoutError.value = false;
  try {
    await auth.logout();
    if (!disposed && !auth.token) await router.push("/login");
  } catch {
    if (current(account)) logoutError.value = true;
  } finally {
    if (!disposed) loggingOut.value = false;
  }
};

const refreshProfile = async () => {
  if (refreshing.value || refreshUncertain.value || loading.value) return;
  const account = accountEpoch;
  requestEpoch++;
  refreshing.value = true;
  refreshError.value = false;
  try {
    await http.post("/api/profile/me/refresh");
    if (!current(account)) return;
    await loadData();
  } catch (error) {
    if (!current(account)) return;
    refreshError.value = true;
    refreshUncertain.value =
      !error?.response?.status || error.response.status >= 500;
  } finally {
    if (current(account)) refreshing.value = false;
  }
};

const loadData = async () => {
  const account = accountEpoch,
    request = ++requestEpoch;
  const isStudent = auth.isStudent;
  loading.value = true;
  loadError.value = false;
  try {
    const [profileRes, statsRes, assignRes, enrollRes] =
      await Promise.allSettled([
        http.get("/api/profile/me", { silentHttpError: true }),
        isStudent
          ? http.get("/api/stats/student/dashboard", { silentHttpError: true })
          : Promise.resolve(null),
        isStudent
          ? http.get("/api/assignments/learning", { silentHttpError: true })
          : Promise.resolve(null),
        http.get("/api/enrollments", { silentHttpError: true }),
      ]);
    if (!current(account, request)) return;
    const read = (result) =>
      result.status === "fulfilled" ? result.value?.data?.data : null;
    const profileData = read(profileRes),
      dashboard = read(statsRes),
      assignments = read(assignRes),
      enrollments = read(enrollRes);
    profileLoaded.value = Boolean(
      profileRes.status === "fulfilled" &&
        (profileData === null ||
          (typeof profileData === "object" && !Array.isArray(profileData))),
    );
    statsLoaded.value = Boolean(
      isStudent &&
        dashboard &&
        typeof dashboard === "object" &&
        !Array.isArray(dashboard),
    );
    const records = (value) =>
      Array.isArray(value) &&
      value.every(
        (item) => item && typeof item === "object" && !Array.isArray(item),
      );
    assignmentsLoaded.value = isStudent && records(assignments);
    profile.value = profileLoaded.value ? profileData : null;
    stats.value = {
      studyHours:
        numeric(profileData?.totalStudySeconds) === null
          ? null
          : Number((numeric(profileData.totalStudySeconds) / 3600).toFixed(1)),
      courses: records(enrollments) ? enrollments.length : null,
      assignments: statsLoaded.value
        ? numeric(dashboard.submittedAssignments)
        : null,
      streak: profileLoaded.value ? numeric(profileData?.streakDays) : null,
    };
    weeklyData.value = statsLoaded.value ? buildWeeklyHours(dashboard) : [];
    recentAssignments.value = assignmentsLoaded.value
      ? assignments.slice(0, 5).map((item) => ({
          ...item,
          score: numeric(item.score),
          courseDisplay:
            item.courseTitle || item.courseName || t("me.common.unassigned"),
        }))
      : [];
    loadError.value = !records(enrollments);
    if (profileLoaded.value) {
      refreshUncertain.value = false;
      refreshError.value = false;
    }
  } catch {
    if (current(account, request)) loadError.value = true;
  } finally {
    if (current(account, request)) {
      hasLoaded.value = true;
      loading.value = false;
    }
  }
};

const refreshAccount = () => {
  accountEpoch++;
  requestEpoch++;
  profile.value = null;
  stats.value = emptyStats();
  recentAssignments.value = [];
  weeklyData.value = [];
  hasLoaded.value = false;
  profileLoaded.value = false;
  statsLoaded.value = false;
  assignmentsLoaded.value = false;
  loadError.value = false;
  refreshError.value = false;
  refreshUncertain.value = false;
  logoutError.value = false;
  refreshing.value = false;
  showSettings.value = false;
  loading.value = false;
  if (auth.token) void loadData();
};

watch(
  () => [auth.accountRevision, auth.profile?.id, Boolean(auth.token)],
  refreshAccount,
  { flush: "sync", immediate: true },
);

onBeforeUnmount(() => {
  disposed = true;
  accountEpoch++;
  requestEpoch++;
});

  return {
    router,
    auth,
    t,
    isDark,
    displayNumber,
    loading,
    refreshError,
    refreshUncertain,
    logoutError,
    loggingOut,
    displayName,
    roleLabel,
    profile,
    refreshing,
    recentAssignments,
    weeklyData,
    profileLoaded,
    statsLoaded,
    assignmentsLoaded,
    showSettings,
    overviewStats,
    stats,
    maxHours,
    totalHours,
    weeklyHasSignal,
    focusTags,
    weakTopics,
    riskFlags,
    learningStyleLabel,
    joinedDaysLabel,
    streakDaysLabel,
    pageWarningVisible,
    formatDate,
    formatRatio,
    getStatusClass,
    changeTheme,
    handleLogout,
    refreshProfile,
    loadData,
  };
}
