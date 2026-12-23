<template>
  <AdminPageShell
    compact
    :badge="t('admin.dashboard.hero.badge')"
    :kicker="t('admin.dashboard.hero.kicker')"
    :title="t('admin.dashboard.hero.title')"
    :description="t('admin.dashboard.hero.description')"
  >
    <template #actions>
      <router-link to="/admin/users" class="shell-link">
        {{ t("admin.dashboard.actions.openUsers") }}
      </router-link>
      <router-link to="/admin/logs" class="shell-link shell-link--soft">
        {{ t("admin.dashboard.actions.openLogs") }}
      </router-link>
    </template>

    <div class="admin-dashboard">
      <div v-if="statsError" class="dashboard-alert">
        <strong>{{ t("admin.dashboard.errors.statsTitle") }}</strong>
        <span>{{ t("admin.dashboard.errors.statsDescription") }}</span>
        <el-button type="primary" plain @click="loadStats">
          {{ t("admin.dashboard.actions.retry") }}
        </el-button>
      </div>

      <div class="dashboard-grid dashboard-grid--lead">
        <section class="section-card section-card--compact">
          <div class="section-header">
            <div>
              <h2 class="section-title">
                {{ t("admin.dashboard.sections.recentUsers") }}
              </h2>
            </div>
            <router-link to="/admin/users" class="view-all">
              {{ t("admin.dashboard.actions.viewAll") }}
            </router-link>
          </div>

          <div v-if="usersLoading" class="section-placeholder">
            <div v-for="i in 3" :key="i" class="placeholder-row"></div>
          </div>
          <div
            v-else-if="usersError"
            class="section-empty section-empty--error"
          >
            <strong>{{
              t("admin.dashboard.empty.recentUsersErrorTitle")
            }}</strong>
            <p>{{ usersError }}</p>
            <div class="section-empty__actions">
              <el-button type="primary" plain @click="loadRecentUsers">
                {{ t("admin.dashboard.actions.retry") }}
              </el-button>
            </div>
          </div>
          <div v-else-if="recentUsers.length" class="users-list">
            <div
              v-for="user in displayedRecentUsers"
              :key="user.id"
              class="user-item"
            >
              <div class="user-avatar">
                {{ user.username?.charAt(0) || "U" }}
              </div>
              <div class="user-info">
                <span class="user-name">{{
                  user.nickname || user.username
                }}</span>
                <span class="user-email">{{
                  user.email || t("admin.dashboard.users.noEmail")
                }}</span>
              </div>
              <span class="user-role" :class="user.role?.toLowerCase()">
                {{ getRoleLabel(user.role) }}
              </span>
            </div>
            <button
              v-if="hasHiddenRecentUsers"
              type="button"
              class="list-toggle"
              @click="usersExpanded = !usersExpanded"
            >
              {{
                usersExpanded
                  ? t("admin.dashboard.actions.collapse")
                  : t("admin.dashboard.actions.expandMore", {
                      count: hiddenRecentUsersCount,
                    })
              }}
            </button>
          </div>
          <div v-else class="section-empty">
            <strong>{{ t("admin.dashboard.empty.recentUsersTitle") }}</strong>
            <p>{{ t("admin.dashboard.empty.recentUsersDescription") }}</p>
            <div class="section-empty__actions">
              <router-link to="/admin/users" class="state-link">
                {{ t("admin.dashboard.empty.recentUsersAction") }}
              </router-link>
            </div>
          </div>
        </section>

        <section class="section-card section-card--compact">
          <div class="section-header">
            <div>
              <h2 class="section-title">
                {{ t("admin.dashboard.sections.recentActivity") }}
              </h2>
            </div>
            <router-link to="/admin/logs" class="view-all">
              {{ t("admin.dashboard.actions.viewAll") }}
            </router-link>
          </div>

          <div v-if="logsLoading" class="section-placeholder">
            <div
              v-for="i in 4"
              :key="i"
              class="placeholder-row placeholder-row--compact"
            ></div>
          </div>
          <div v-else-if="logsError" class="section-empty section-empty--error">
            <strong>{{
              t("admin.dashboard.empty.recentActivityErrorTitle")
            }}</strong>
            <p>{{ logsError }}</p>
            <div class="section-empty__actions">
              <el-button type="primary" plain @click="loadRecentLogs">
                {{ t("admin.dashboard.actions.retry") }}
              </el-button>
            </div>
          </div>
          <div v-else-if="recentLogs.length" class="activity-list">
            <div
              v-for="log in displayedRecentLogs"
              :key="log.id || `${log.activityType}-${log.occurredAt}`"
              class="activity-item"
            >
              <div class="activity-dot"></div>
              <div class="activity-content">
                <div class="activity-head">
                  <span class="activity-tag">{{
                    getLogTypeLabel(log.activityType)
                  }}</span>
                  <span class="activity-text">{{ getLogHeadline(log) }}</span>
                </div>
                <span v-if="getLogContext(log)" class="activity-meta">{{
                  getLogContext(log)
                }}</span>
                <span class="activity-time">{{
                  formatTime(log.occurredAt)
                }}</span>
              </div>
            </div>
            <button
              v-if="hasHiddenRecentLogs"
              type="button"
              class="list-toggle"
              @click="logsExpanded = !logsExpanded"
            >
              {{
                logsExpanded
                  ? t("admin.dashboard.actions.collapse")
                  : t("admin.dashboard.actions.expandMore", {
                      count: hiddenRecentLogsCount,
                    })
              }}
            </button>
          </div>
          <div v-else class="section-empty">
            <strong>{{
              t("admin.dashboard.empty.recentActivityTitle")
            }}</strong>
            <p>{{ t("admin.dashboard.empty.recentActivityDescription") }}</p>
            <div class="section-empty__actions">
              <router-link to="/admin/logs" class="state-link">
                {{ t("admin.dashboard.empty.recentActivityAction") }}
              </router-link>
            </div>
          </div>
        </section>
      </div>

      <section class="governance-queue">
        <div class="section-header governance-queue__header">
          <div>
            <h2 class="section-title">
              {{ t("admin.dashboard.sections.priorityTitle") }}
            </h2>
            <p class="governance-queue__description">
              {{ t("admin.dashboard.sections.priorityDescription") }}
            </p>
          </div>
          <router-link
            :to="primaryGovernanceItem.to"
            class="queue-lead__action"
          >
            {{ primaryGovernanceItem.action }}
          </router-link>
        </div>

        <dl class="queue-metrics">
          <div
            v-for="item in queueSnapshotItems"
            :key="item.key"
            class="queue-stat"
          >
            <dt>{{ item.label }}</dt>
            <dd class="queue-stat__value tabular-nums">{{ item.value }}</dd>
            <dd class="queue-stat__hint">{{ item.hint }}</dd>
          </div>
        </dl>

        <div class="queue-rows">
          <article
            v-for="item in secondaryGovernanceItems"
            :key="item.key"
            class="queue-row"
          >
            <div class="queue-row__copy">
              <strong>{{ item.title }}</strong>
              <p>{{ item.description }}</p>
            </div>
            <router-link :to="item.to" class="governance-focus__link">
              {{ item.action }}
            </router-link>
          </article>
        </div>
      </section>
    </div>
  </AdminPageShell>
</template>

<script setup>
import { ref, computed, onMounted, watch } from "vue";
import { useI18n } from "vue-i18n";
import dayjs from "dayjs";
import relativeTime from "dayjs/plugin/relativeTime";
import "dayjs/locale/zh-cn";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import http from "../../../api/http";
import {
  getAdminActivityContext,
  getAdminActivityHeadline,
  getAdminActivityTypeLabel,
  normalizeAdminActivityPage,
} from "../../../utils/adminActivity";

dayjs.extend(relativeTime);

const { t, locale } = useI18n();

const stats = ref({ users: 0, courses: 0, classes: 0, resources: 0 });
const recentUsers = ref([]);
const recentLogs = ref([]);
const statsLoading = ref(true);
const usersLoading = ref(true);
const logsLoading = ref(true);
const statsError = ref(false);
const usersError = ref("");
const logsError = ref("");
const usersExpanded = ref(false);
const logsExpanded = ref(false);
const PREVIEW_LIMIT = 5;

const displayedRecentUsers = computed(() =>
  usersExpanded.value
    ? recentUsers.value
    : recentUsers.value.slice(0, PREVIEW_LIMIT),
);

const displayedRecentLogs = computed(() =>
  logsExpanded.value
    ? recentLogs.value
    : recentLogs.value.slice(0, PREVIEW_LIMIT),
);

const hiddenRecentUsersCount = computed(() =>
  Math.max(recentUsers.value.length - PREVIEW_LIMIT, 0),
);

const hiddenRecentLogsCount = computed(() =>
  Math.max(recentLogs.value.length - PREVIEW_LIMIT, 0),
);

const hasHiddenRecentUsers = computed(
  () => recentUsers.value.length > PREVIEW_LIMIT,
);
const hasHiddenRecentLogs = computed(
  () => recentLogs.value.length > PREVIEW_LIMIT,
);

const latestActivityHeadline = computed(() =>
  recentLogs.value.length
    ? getAdminActivityHeadline(recentLogs.value[0])
    : t("admin.dashboard.governance.logs.emptyHelper"),
);

const governanceFocusItems = computed(() => {
  const latestUser = recentUsers.value[0] || null;
  const latestLog = recentLogs.value[0] || null;
  return [
    {
      key: "users",
      ready: Boolean(latestUser),
      eyebrow: t("admin.dashboard.sections.userQueueEyebrow"),
      title:
        latestUser?.nickname ||
        latestUser?.username ||
        t("admin.dashboard.sections.recentUsers"),
      description: latestUser
        ? latestUser.email || t("admin.dashboard.users.noEmail")
        : t("admin.dashboard.empty.recentUsersDescription"),
      action: t("admin.dashboard.actions.processUsers"),
      to: "/admin/users",
    },
    {
      key: "logs",
      ready: Boolean(latestLog),
      eyebrow: t("admin.dashboard.sections.logQueueEyebrow"),
      title: latestLog
        ? getAdminActivityHeadline(latestLog)
        : t("admin.dashboard.sections.recentActivity"),
      description: latestLog
        ? `${getAdminActivityContext(latestLog) || latestActivityHeadline.value} · ${formatTime(
            latestLog.occurredAt,
          )}`
        : t("admin.dashboard.empty.recentActivityDescription"),
      action: t("admin.dashboard.actions.openLogs"),
      to: "/admin/logs",
    },
    {
      key: "resources",
      ready: true,
      eyebrow: t("admin.dashboard.governance.resources.eyebrow"),
      title: t("admin.dashboard.governance.resources.title"),
      description: t("admin.dashboard.governance.resources.helper", {
        count: stats.value.resources || 0,
      }),
      action: t("admin.dashboard.governance.resources.action"),
      to: "/admin/resources",
    },
    {
      key: "system",
      ready: true,
      eyebrow: t("admin.dashboard.governance.system.eyebrow"),
      title: t("admin.dashboard.governance.system.title"),
      description: t("admin.dashboard.governance.system.helper", {
        courses: stats.value.courses || 0,
        classes: stats.value.classes || 0,
      }),
      action: t("admin.dashboard.governance.system.action"),
      to: "/admin/settings",
    },
  ];
});

const primaryGovernanceItem = computed(
  () =>
    governanceFocusItems.value.find((item) => item.ready) ||
    governanceFocusItems.value[0],
);

const secondaryGovernanceItems = computed(() =>
  governanceFocusItems.value.filter(
    (item) => item.key !== primaryGovernanceItem.value?.key,
  ),
);

const queueSnapshotItems = computed(() => [
  {
    key: "users",
    label: t("admin.dashboard.governance.users.title"),
    value:
      statsLoading.value || statsError.value
        ? "—"
        : String(stats.value.users || 0),
    hint: t("admin.dashboard.governance.users.helper", {
      count: recentUsers.value.length,
    }),
  },
  {
    key: "resources",
    label: t("admin.dashboard.governance.resources.title"),
    value:
      statsLoading.value || statsError.value
        ? "—"
        : String(stats.value.resources || 0),
    hint: t("admin.dashboard.governance.resources.helper", {
      count: stats.value.resources || 0,
    }),
  },
  {
    key: "system",
    label: t("admin.dashboard.governance.system.title"),
    value:
      statsLoading.value || statsError.value
        ? "—"
        : String(stats.value.classes || 0),
    hint: t("admin.dashboard.governance.system.helper", {
      courses: stats.value.courses || 0,
      classes: stats.value.classes || 0,
    }),
  },
]);

const getRoleLabel = (r) =>
  ({
    STUDENT: t("common.roles.student"),
    TEACHER: t("common.roles.teacher"),
    ADMIN: t("common.roles.admin"),
  })[r] || t("common.roles.user");

const formatTime = (date) => (date ? dayjs(date).fromNow() : "");
const getLogHeadline = (log) => getAdminActivityHeadline(log);
const getLogTypeLabel = (type) => getAdminActivityTypeLabel(type);
const getLogContext = (log) => getAdminActivityContext(log);

const loadStats = async () => {
  statsLoading.value = true;
  statsError.value = false;
  try {
    const { data } = await http.get("/api/admin/stats", {
      silentHttpError: true,
    });
    stats.value = data.data || {};
  } catch (e) {
    console.error("[AdminDashboard] load stats failed", e);
    stats.value = { users: 0, courses: 0, classes: 0, resources: 0 };
    statsError.value = true;
  } finally {
    statsLoading.value = false;
  }
};

const loadRecentUsers = async () => {
  usersLoading.value = true;
  usersError.value = "";
  try {
    const { data } = await http.get("/api/admin/users", {
      params: { size: 5 },
      silentHttpError: true,
    });
    recentUsers.value = data.data?.records || [];
  } catch (e) {
    console.error("[AdminDashboard] load recent users failed", e);
    recentUsers.value = [];
    usersError.value = t("admin.dashboard.errors.recentUsersDescription");
  } finally {
    usersLoading.value = false;
  }
};

const loadRecentLogs = async () => {
  logsLoading.value = true;
  logsError.value = "";
  try {
    const { data } = await http.get("/api/admin/logs", {
      params: { size: 10 },
      silentHttpError: true,
    });
    recentLogs.value = normalizeAdminActivityPage(data.data).records;
  } catch (e) {
    console.error("[AdminDashboard] load recent logs failed", e);
    recentLogs.value = [];
    logsError.value = t("admin.dashboard.errors.recentActivityDescription");
  } finally {
    logsLoading.value = false;
  }
};

watch(
  locale,
  (value) => {
    dayjs.locale(value === "zh-CN" ? "zh-cn" : "en");
  },
  { immediate: true },
);

onMounted(async () => {
  await Promise.all([loadStats(), loadRecentUsers(), loadRecentLogs()]);
});
</script>

<style scoped>
.admin-dashboard {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.shell-link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 36px;
  padding: 0 14px;
  border-radius: var(--radius-base);
  background: rgba(var(--color-primary-rgb), 0.1);
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  color: var(--color-primary);
  font-size: 13px;
  font-weight: 700;
  text-decoration: none;
}

.shell-link--soft {
  background: var(--surface-2);
  color: var(--color-text-secondary);
}

.dashboard-alert {
  display: grid;
  gap: 8px;
  padding: 12px 14px;
  border-radius: var(--radius-lg);
  border: 1px solid var(--color-warning);
  background: var(--color-warning-soft);
  color: var(--text-primary);
}

.dashboard-alert strong {
  color: #7c2d12;
  font-size: 0.96rem;
}

.dashboard-alert span {
  line-height: 1.6;
}

.governance-queue,
.section-card {
  border-radius: var(--radius-lg);
  border: var(--glass-border);
  background: var(--color-surface);
  box-shadow: var(--shadow-sm);
}

.governance-queue {
  padding: 16px 20px;
  background: var(--surface-1);
  border: 1px solid var(--border-default);
}

.governance-queue__header {
  margin-bottom: 16px;
  align-items: center;
}

.governance-queue__description {
  margin: 4px 0 0;
  color: var(--color-text-secondary);
  line-height: 1.45;
  font-size: 0.82rem;
}

.queue-metrics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  margin: 0;
  padding: 16px 0;
  border-top: 1px solid var(--border-subtle);
  border-bottom: 1px solid var(--border-subtle);
}

.queue-stat {
  display: grid;
  gap: 4px;
  padding: 0 20px 0 0;
}

.queue-stat + .queue-stat {
  padding-left: 20px;
  border-left: 1px solid var(--border-subtle);
}

.queue-stat dt {
  color: var(--color-text-secondary);
  font-size: 0.78rem;
  font-weight: 500;
}

.queue-stat dd {
  margin: 0;
}

.queue-stat__value {
  color: var(--color-text);
  font-family: var(--font-serif);
  font-size: 1.5rem;
  font-weight: 600;
  line-height: 1.2;
}

.queue-stat__hint {
  color: var(--color-text-muted);
  font-size: 0.75rem;
  line-height: 1.4;
}

.queue-lead__action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  min-height: 34px;
  padding: 0 12px;
  border-radius: var(--radius-base);
  background: var(--color-primary);
  color: var(--text-inverse);
  font-size: 13px;
  font-weight: 600;
  text-decoration: none;
  white-space: nowrap;
  transition: opacity var(--transition-fast);
}

.queue-lead__action:hover {
  opacity: 0.92;
}

.queue-rows {
  display: grid;
}

.queue-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 0;
}

.queue-row + .queue-row {
  border-top: 1px solid var(--border-subtle);
}

.queue-row__copy {
  display: grid;
  gap: 2px;
  min-width: 0;
}

.queue-row__copy strong {
  color: var(--color-text);
  font-size: 0.9rem;
  line-height: 1.35;
}

.queue-row__copy p {
  margin: 0;
  color: var(--color-text-secondary);
  line-height: 1.45;
  font-size: 12px;
}

.governance-focus__link {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  min-height: 32px;
  padding: 0 10px;
  border-radius: var(--radius-base);
  border: 1px solid var(--border-default);
  background: var(--surface-2);
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 600;
  text-decoration: none;
  white-space: nowrap;
}

.governance-focus__link:hover {
  border-color: rgba(var(--color-primary-rgb), 0.35);
}

.section-eyebrow {
  color: var(--color-text-muted);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.1em;
  text-transform: uppercase;
}

.section-title {
  margin: 0;
  color: var(--color-text);
}

.view-all,
.state-link {
  display: inline-flex;
  align-items: center;
  color: var(--color-primary);
  font-size: 13px;
  font-weight: 700;
  text-decoration: none;
}

.dashboard-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.dashboard-grid--lead {
  align-items: start;
}

.section-card {
  padding: 16px;
}

.section-card--compact {
  padding: 16px;
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 12px;
}

.section-placeholder {
  display: grid;
  gap: 10px;
}

.placeholder-row {
  height: 64px;
  border-radius: var(--radius-card);
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
}

.placeholder-row--compact {
  height: 52px;
}

.users-list,
.activity-list {
  display: grid;
  gap: 8px;
}

.list-toggle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  justify-self: start;
  min-height: 34px;
  margin-top: 2px;
  padding: 0 13px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  border-radius: 999px;
  background: rgba(var(--color-primary-rgb), 0.08);
  color: var(--color-primary);
  font: inherit;
  font-size: 12px;
  font-weight: 800;
  cursor: pointer;
  transition:
    background var(--transition-fast),
    border-color var(--transition-fast),
    transform var(--transition-fast);
}

.list-toggle:hover {
  border-color: rgba(var(--color-primary-rgb), 0.24);
  background: rgba(var(--color-primary-rgb), 0.12);
  transform: translateY(-1px);
}

.list-toggle:focus-visible {
  outline: 3px solid rgba(var(--color-primary-rgb), 0.16);
  outline-offset: 2px;
}

.user-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px;
  border-radius: var(--radius-card);
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
}

.user-avatar {
  width: 40px;
  height: 40px;
  border-radius: var(--radius-md);
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(var(--color-primary-rgb), 0.12);
  color: var(--color-primary);
  font-weight: 600;
}

.user-info {
  flex: 1;
  display: grid;
  gap: 4px;
}

.user-name {
  color: var(--color-text);
  font-weight: 700;
}

.user-email,
.activity-meta,
.activity-time {
  color: var(--color-text-secondary);
  font-size: 13px;
}

.user-role {
  display: inline-flex;
  align-items: center;
  min-height: 28px;
  padding: 0 12px;
  border-radius: 999px;
  background: rgba(var(--color-primary-rgb), 0.08);
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 600;
}

.activity-item {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 12px 0;
  border-top: 1px solid rgba(var(--color-primary-rgb), 0.08);
}

.activity-item:first-child {
  padding-top: 0;
  border-top: none;
}

.activity-dot {
  width: 10px;
  height: 10px;
  margin-top: 7px;
  border-radius: 999px;
  background: var(--color-primary);
  flex: none;
}

.activity-content {
  display: grid;
  gap: 4px;
  min-width: 0;
}

.activity-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.activity-tag {
  display: inline-flex;
  align-items: center;
  padding: 2px 6px;
  border-radius: var(--radius-xs);
  border: 1px solid var(--border-default);
  background: var(--surface-2);
  color: var(--color-text-secondary);
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
}

.activity-text {
  color: var(--color-text);
  font-weight: 600;
  line-height: 1.45;
}

.section-empty {
  display: grid;
  gap: 8px;
  justify-items: start;
  min-height: 108px;
  padding: 14px;
  border-radius: var(--radius-base);
  border: 1px dashed var(--border-default);
  background: var(--surface-2);
  color: var(--color-text-secondary);
}

.section-empty strong {
  color: var(--color-text);
}

.section-empty p {
  margin: 0;
  line-height: 1.6;
}

.section-empty__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.section-empty--error {
  border-style: solid;
  border-color: var(--color-danger);
  background: var(--color-danger-soft);
  color: var(--text-primary);
}

.section-empty--error strong {
  color: var(--color-danger);
}

@keyframes shimmer {
  0% {
    background-position: 200% 0;
  }

  100% {
    background-position: -200% 0;
  }
}

@media (max-width: 960px) {
  .queue-metrics,
  .dashboard-grid {
    grid-template-columns: 1fr;
  }

  .queue-stat {
    padding: 8px 0;
  }

  .queue-stat + .queue-stat {
    padding-left: 0;
    border-left: none;
    border-top: 1px solid var(--border-subtle);
  }
}

@media (max-width: 720px) {
  .governance-queue,
  .section-card {
    padding: 16px;
  }

  .queue-row {
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
  }

  .section-header {
    flex-direction: column;
  }
}
</style>
