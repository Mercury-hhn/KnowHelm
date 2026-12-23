import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useRouter } from "vue-router";
import { useAuthStore } from "@/store/auth";
import { useWebSocket } from "@/hooks/useWebSocket";
import http from "../../api/http";
import dayjs from "dayjs";
import relativeTime from "dayjs/plugin/relativeTime";
import "dayjs/locale/zh-cn";
import {
  AlertTriangle,
  ArrowRight,
  Bell,
  Bot,
  Calendar,
  CheckCircle,
  CheckSquare,
  Inbox,
  Info,
  Megaphone,
  RefreshCw,
  Trash2,
  User,
  X,
} from "lucide-vue-next";
import { formatSimpleRichText } from "@/utils/safeHtml";
import notify from "@/utils/notify";

export function useNoticesPage() {
dayjs.extend(relativeTime);

dayjs.locale("zh-cn");

const { t, locale } = useI18n();

const auth = useAuthStore();

const authorized = () =>
  Boolean(
    auth.token && ["STUDENT", "TEACHER", "ADMIN"].includes(auth.profile?.role),
  );

const router = useRouter();

const activeTab = ref("notices");

const loading = ref(true);

const announcementsLoading = ref(true);

const notifications = ref([]);

const announcements = ref([]);

const showDetail = ref(false);

const selectedAnnouncement = ref(null);

const serverUnreadCount = ref(null);

const notificationError = ref("");

const announcementError = ref("");

const metaError = ref(false);

const metaLoaded = ref(false);

const writing = ref(false);

let listRequest = 0;

let metaRequest = 0;

let announcementRequest = 0;

const missedNotifications = ref([]);

let accountEpoch = 0;

const unreadCount = computed(() => serverUnreadCount.value);

const missedCount = computed(() =>
  metaLoaded.value ? missedNotifications.value.length : "--",
);

const importantCount = computed(() =>
  !auth.token || announcementsLoading.value || announcementError.value
    ? "--"
    : priorityAnnouncementCount.value,
);

const loadErrorMessage = (error) =>
  t(
    error?.response?.status === 403
      ? "noticesPage.states.forbidden"
      : "noticesPage.states.loadFailed",
  );

const latestAnnouncement = computed(() => announcements.value[0] || null);

const priorityAnnouncementCount = computed(
  () => announcements.value.filter((item) => item.priority === "HIGH").length,
);

const activeSectionEyebrow = computed(() =>
  activeTab.value === "notices"
    ? t("noticesPage.sections.inboxEyebrow")
    : t("noticesPage.sections.announcementEyebrow"),
);

const activeSectionTitle = computed(() =>
  activeTab.value === "notices"
    ? t("noticesPage.sections.inboxTitle")
    : t("noticesPage.sections.announcementTitle"),
);

const activeSectionDescription = computed(() =>
  activeTab.value === "notices"
    ? t("noticesPage.sections.inboxDescription")
    : t("noticesPage.sections.announcementDescription"),
);

const summaryCards = computed(() => [
  {
    key: "unread",
    label: t("noticesPage.summary.unread"),
    value: unreadCount.value,
    hint: t("noticesPage.summary.unreadHint"),
    icon: Inbox,
    gradient:
      "linear-gradient(135deg, var(--color-primary), var(--color-info))",
  },
  {
    key: "missed",
    label: t("noticesPage.summary.missed"),
    value: metaLoaded.value ? missedNotifications.value.length : null,
    hint: t("noticesPage.summary.missedHint"),
    icon: RefreshCw,
    gradient:
      "linear-gradient(135deg, var(--color-warning), var(--color-accent))",
  },
  {
    key: "announcements",
    label: t("noticesPage.summary.announcements"),
    value:
      !auth.token || announcementsLoading.value || announcementError.value
        ? null
        : announcements.value.length,
    hint: t("noticesPage.summary.announcementsHint"),
    icon: Megaphone,
    gradient:
      "linear-gradient(135deg, var(--color-secondary), var(--color-primary))",
  },
  {
    key: "important",
    label: t("noticesPage.summary.important"),
    value: importantCount.value,
    hint: t("noticesPage.summary.importantHint"),
    icon: AlertTriangle,
    gradient:
      "linear-gradient(135deg, var(--color-danger), var(--color-warning))",
  },
]);

const formattedAnnouncementContent = computed(() =>
  formatSimpleRichText(selectedAnnouncement.value?.content),
);

const revealFocusedTab = ({ currentTarget }) => {
  const rect = currentTarget.getBoundingClientRect();
  const visibleTarget = document.elementFromPoint(
    rect.left + rect.width / 2,
    rect.top + rect.height / 2,
  );
  if (!currentTarget.contains(visibleTarget))
    currentTarget.scrollIntoView({ block: "center", inline: "nearest" });
};

const formatTime = (date) =>
  date && dayjs(date).isValid()
    ? dayjs(date)
        .locale(locale.value.startsWith("zh") ? "zh-cn" : "en")
        .fromNow()
    : "--";

const formatDate = (date) => (date ? dayjs(date).format("YYYY-MM-DD") : "");

const limitText = (text, max = 100) =>
  text && text.length > max ? `${text.slice(0, max)}...` : text || "";

const getTypeIcon = (type) => {
  const icons = {
    ASSIGNMENT: AlertTriangle,
    GRADE: CheckCircle,
    SYSTEM: Info,
    MESSAGE: Bot,
  };
  return icons[type] || Bell;
};

const getTypeLabel = (type) => {
  const labels = {
    ASSIGNMENT: t("noticesPage.types.assignment"),
    GRADE: t("noticesPage.types.grade"),
    SYSTEM: t("noticesPage.types.system"),
    MESSAGE: t("noticesPage.types.message"),
  };
  return labels[type] || t("noticesPage.types.default");
};

const getTypeClass = (type) => `type-${(type || "default").toLowerCase()}`;

const mutateNotifications = async (request, apply, successKey, failureKey) => {
  if (writing.value || !authorized()) return false;
  const scope = accountEpoch;
  writing.value = true;
  ++listRequest;
  ++metaRequest;
  loading.value = false;
  try {
    await request();
    if (scope !== accountEpoch) return false;
    apply();
    serverUnreadCount.value = null;
    metaLoaded.value = false;
    if (successKey) notify.success(t(successKey));
    await Promise.all([loadNotifications(), loadNotificationMeta()]);
    return scope === accountEpoch;
  } catch (error) {
    if (scope === accountEpoch) {
      notify.error(error?.response?.data?.msg || t(failureKey));
      // A transport error can hide a committed write. Re-read, never auto-retry.
      await Promise.all([loadNotifications(), loadNotificationMeta()]);
    }
    return false;
  } finally {
    if (scope === accountEpoch) writing.value = false;
  }
};

const handleNotificationClick = async (item) => {
  const scope = accountEpoch;
  if (writing.value) return;
  if (!item.read) {
    await mutateNotifications(
      () => http.put(`/api/notifications/${item.id}/read`),
      () => {
        item.read = true;
      },
      null,
      "noticesPage.messages.readFailed",
    );
  }
  if (scope !== accountEpoch) return;
  // Server-provided links may only navigate within this application.
  if (
    typeof item.link === "string" &&
    item.link.startsWith("/") &&
    !item.link.startsWith("//") &&
    !item.link.includes("\\")
  ) {
    router.push(item.link);
  }
};

const markAllAsRead = () =>
  mutateNotifications(
    () => http.put("/api/notifications/mark-all-read"),
    () => {
      notifications.value.forEach((item) => {
        item.read = true;
      });
      missedNotifications.value = [];
    },
    "noticesPage.messages.markAllReadSuccess",
    "noticesPage.messages.markAllReadFailed",
  );

const clearAll = () =>
  mutateNotifications(
    () => http.delete("/api/notifications/clear"),
    () => {
      notifications.value = [];
      missedNotifications.value = [];
    },
    "noticesPage.messages.clearSuccess",
    "noticesPage.messages.clearFailed",
  );

const deleteNotification = (id) =>
  mutateNotifications(
    () => http.delete(`/api/notifications/${id}`),
    () => {
      notifications.value = notifications.value.filter(
        (item) => item.id !== id,
      );
    },
    null,
    "noticesPage.messages.deleteFailed",
  );

const viewAnnouncement = (item) => {
  selectedAnnouncement.value = item;
  showDetail.value = true;
};

const loadNotifications = async () => {
  if (!authorized()) return;
  const scope = accountEpoch;
  const request = ++listRequest;
  const current = () => scope === accountEpoch && request === listRequest;
  loading.value = true;
  notificationError.value = "";
  try {
    const { data } = await http.get("/api/notifications/history", {
      silentHttpError: true,
    });
    if (!current()) return;
    if (!Array.isArray(data?.data))
      throw new Error("Invalid notification history");
    notifications.value = data.data;
  } catch (error) {
    if (!current()) return;
    notifications.value = [];
    notificationError.value = loadErrorMessage(error);
  } finally {
    if (current()) loading.value = false;
  }
};

const loadNotificationMeta = async () => {
  if (!authorized()) return;
  const scope = accountEpoch;
  const request = ++metaRequest;
  metaError.value = false;
  const [unreadRes, missedRes] = await Promise.allSettled([
    http.get("/api/notifications/unread-count", { silentHttpError: true }),
    http.get("/api/notifications/missed", { silentHttpError: true }),
  ]);
  if (scope !== accountEpoch || request !== metaRequest) return;
  const count =
    unreadRes.status === "fulfilled" ? unreadRes.value.data?.data?.count : null;
  const missed =
    missedRes.status === "fulfilled" ? missedRes.value.data?.data : null;
  serverUnreadCount.value =
    typeof count === "number" && Number.isInteger(count) && count >= 0
      ? count
      : null;
  metaLoaded.value = Array.isArray(missed);
  missedNotifications.value = metaLoaded.value ? missed : [];
  metaError.value = serverUnreadCount.value === null || !metaLoaded.value;
};

const loadAnnouncements = async () => {
  if (!authorized()) return;
  const scope = accountEpoch;
  const request = ++announcementRequest;
  const current = () =>
    scope === accountEpoch && request === announcementRequest;
  announcementsLoading.value = true;
  announcementError.value = "";
  try {
    const { data } = await http.get("/api/notices", { silentHttpError: true });
    if (!current()) return;
    if (!Array.isArray(data?.data)) throw new Error("Invalid announcements");
    announcements.value = [...data.data].sort(
      (a, b) => dayjs(b.createdAt).valueOf() - dayjs(a.createdAt).valueOf(),
    );
    if (
      selectedAnnouncement.value &&
      !announcements.value.some(
        (item) => item.id === selectedAnnouncement.value.id,
      )
    ) {
      selectedAnnouncement.value = null;
      showDetail.value = false;
    }
  } catch (error) {
    if (!current()) return;
    announcements.value = [];
    selectedAnnouncement.value = null;
    showDetail.value = false;
    announcementError.value = loadErrorMessage(error);
  } finally {
    if (current()) announcementsLoading.value = false;
  }
};

const refreshAccount = () => {
  ++accountEpoch;
  ++listRequest;
  ++metaRequest;
  ++announcementRequest;
  notifications.value = [];
  announcements.value = [];
  missedNotifications.value = [];
  selectedAnnouncement.value = null;
  showDetail.value = false;
  serverUnreadCount.value = null;
  metaLoaded.value = false;
  metaError.value = false;
  notificationError.value = "";
  announcementError.value = "";
  writing.value = false;
  loading.value = false;
  announcementsLoading.value = false;
  if (!authorized()) return;
  void loadNotifications();
  void loadNotificationMeta();
  void loadAnnouncements();
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.profile?.role,
    () => Boolean(auth.token),
  ],
  (next, previous) => {
    if (!previous || next.join(":") === previous.join(":")) return;
    refreshAccount();
  },
  { flush: "sync" },
);

const { connected, notificationRevision } = useWebSocket({ owner: false });

watch(notificationRevision, () => {
  if (!authorized()) return;
  void loadNotifications();
  void loadNotificationMeta();
  void loadAnnouncements();
});

onMounted(refreshAccount);

onBeforeUnmount(() => {
  ++accountEpoch;
});

  return {
    t,
    locale,
    auth,
    authorized,
    router,
    activeTab,
    loading,
    announcementsLoading,
    notifications,
    announcements,
    showDetail,
    selectedAnnouncement,
    serverUnreadCount,
    notificationError,
    announcementError,
    metaError,
    metaLoaded,
    writing,
    listRequest,
    metaRequest,
    announcementRequest,
    missedNotifications,
    accountEpoch,
    unreadCount,
    missedCount,
    importantCount,
    loadErrorMessage,
    latestAnnouncement,
    priorityAnnouncementCount,
    activeSectionEyebrow,
    activeSectionTitle,
    activeSectionDescription,
    summaryCards,
    formattedAnnouncementContent,
    revealFocusedTab,
    formatTime,
    formatDate,
    limitText,
    getTypeIcon,
    getTypeLabel,
    getTypeClass,
    mutateNotifications,
    handleNotificationClick,
    markAllAsRead,
    clearAll,
    deleteNotification,
    viewAnnouncement,
    loadNotifications,
    loadNotificationMeta,
    loadAnnouncements,
    refreshAccount,
    connected,
    notificationRevision,
  };
}
