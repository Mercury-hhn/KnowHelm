<template>
  <div class="teach-overview">
    <section class="hero-section">
      <div class="hero-grid">
        <div class="hero-copy">
          <h1 class="page-title">{{ t("teach.dashboard.hero.title") }}</h1>
          <p class="page-subtitle">
            <span v-if="todayLabel">{{ todayLabel }}</span>
            <span v-if="todayLabel" aria-hidden="true"> · </span>
            <span>{{
              t("teach.dashboard.hero.subtitle", { name: displayName })
            }}</span>
          </p>
          <div v-if="statsError" class="hero-alert" role="alert">
            <strong>{{ t("teach.dashboard.errors.statsTitle") }}</strong>
            <span>{{ t("teach.dashboard.errors.statsDescription") }}</span>
            <button type="button" class="hero-alert__action" @click="loadData">
              {{ t("teach.dashboard.actions.retry") }}
            </button>
          </div>
        </div>

        <div class="hero-summary">
          <strong class="hero-summary__title">{{ heroSummaryTitle }}</strong>
          <p class="hero-summary__description">{{ heroSummaryDescription }}</p>
          <div class="hero-summary__actions">
            <router-link to="/teach/assignments" class="hero-summary__link">
              {{ t("teach.dashboard.actions.viewAllReviews") }}
            </router-link>
            <router-link
              to="/teach/classes"
              class="hero-summary__link hero-summary__link--soft"
            >
              {{ t("teach.dashboard.actions.openClasses") }}
            </router-link>
          </div>
        </div>
      </div>
    </section>

    <div v-if="loading" class="loading-skeleton" role="status" aria-busy="true">
      <span class="sr-only">{{ t("common.loading") }}</span>
      <div class="loading-skeleton__row">
        <div v-for="i in 4" :key="i" class="loading-skeleton__card"></div>
      </div>
      <div class="loading-skeleton__panel"></div>
    </div>
    <div v-else class="content-wrapper">
      <section class="overview-metrics-row" :aria-label="t('teach.dashboard.hero.title')">
        <article
          v-for="item in heroTasks"
          :key="item.key"
          class="priority-task"
        >
          <span class="priority-task__label">{{ item.label }}</span>
          <strong class="priority-task__value">{{ item.value }}</strong>
          <small class="priority-task__hint">{{ item.hint }}</small>
        </article>
      </section>

      <div class="content-grid">
        <div class="content-main">
          <section class="section-card section-card--priority priority-section">
            <div class="section-header">
              <div>
                <h2 class="section-title">
                  {{ t("teach.dashboard.reviews.title") }}
                </h2>
              </div>
              <router-link to="/teach/assignments" class="view-all">
                {{ t("teach.dashboard.actions.viewAllReviews") }}
              </router-link>
            </div>

            <div v-if="pendingReviews.length" class="review-queue">
              <article
                v-for="(item, index) in pendingReviews.slice(0, 4)"
                :key="item.id || index"
                class="review-row"
                :class="{ 'review-row--primary': index === 0 }"
              >
                <div class="review-row__avatar">
                  <Pencil v-if="index === 0" :size="17" />
                  <template v-else>{{ item.studentName?.charAt(0) || "S" }}</template>
                </div>
                <div class="review-row__copy">
                  <strong>{{
                    item.assignmentTitle ||
                    item.title ||
                    t("teach.dashboard.reviews.title")
                  }}</strong>
                  <span v-if="formatReviewMeta(item)">{{
                    formatReviewMeta(item)
                  }}</span>
                </div>
                <div class="review-row__end">
                  <span v-if="item.submittedAt" class="review-row__time">{{
                    formatTime(item.submittedAt)
                  }}</span>
                  <router-link
                    :to="
                      item.assignmentId
                        ? `/teach/assignments/${item.assignmentId}`
                        : '/teach/assignments'
                    "
                    class="review-row__action"
                  >
                    {{ t("teach.dashboard.actions.reviewItem") }}
                  </router-link>
                </div>
              </article>
            </div>
            <div v-else-if="reviewsError" class="guided-empty guided-empty--error">
              <strong>{{ t("teach.dashboard.errors.statsTitle") }}</strong>
              <p>{{ t("teach.dashboard.errors.reviewsDescription") }}</p>
              <button type="button" class="state-action" @click="loadData">
                {{ t("teach.dashboard.actions.retry") }}
              </button>
            </div>
            <div v-else class="guided-empty">
              <strong>{{ t("teach.dashboard.reviews.emptyTitle") }}</strong>
              <p>{{ t("teach.dashboard.reviews.emptyDescription") }}</p>
              <router-link to="/teach/assignments" class="state-link">
                {{ t("teach.dashboard.reviews.emptyAction") }}
              </router-link>
            </div>
          </section>

          <section class="section-card">
            <div class="section-header">
              <div>
                <h2 class="section-title">
                  {{ t("teach.dashboard.courses.title") }}
                </h2>
              </div>
              <div class="section-actions">
                <router-link to="/teach/courses" class="view-all">{{
                  t("teach.dashboard.actions.viewAllCourses")
                }}</router-link>
                <router-link
                  to="/teach/classes"
                  class="view-all view-all--soft"
                  >{{ t("teach.dashboard.actions.openClasses") }}</router-link
                >
              </div>
            </div>

            <div v-if="courses.length" class="context-grid">
              <article
                v-for="(course, index) in courses.slice(0, 4)"
                :key="course.id"
                class="context-card"
              >
                <div
                  class="context-card__badge"
                  :style="{ background: getCourseGradient(index) }"
                >
                  <BookOpen :size="18" />
                </div>
                <div class="context-card__copy">
                  <strong>{{ course.title }}</strong>
                  <span>{{
                    t("teach.dashboard.courses.studentCount", {
                      count: displayStatValue(getCourseStudentCount(course), false),
                    })
                  }}</span>
                </div>
                <router-link
                  :to="`/teach/courses/${course.id}/sections`"
                  :aria-label="t('teach.courseManager.actions.sections')"
                  class="context-card__link"
                >
                  <ArrowRight :size="16" />
                </router-link>
              </article>
            </div>
            <div
              v-else-if="coursesError"
              class="guided-empty guided-empty--error"
            >
              <strong>{{ t("teach.dashboard.errors.statsTitle") }}</strong>
              <p>{{ t("teach.dashboard.errors.coursesDescription") }}</p>
              <button type="button" class="state-action" @click="loadData">
                {{ t("teach.dashboard.actions.retry") }}
              </button>
            </div>
            <div v-else class="guided-empty">
              <strong>{{ t("teach.dashboard.courses.emptyTitle") }}</strong>
              <p>{{ t("teach.dashboard.courses.emptyDescription") }}</p>
              <router-link to="/teach/courses" class="state-link">
                {{ t("teach.dashboard.courses.emptyAction") }}
              </router-link>
            </div>
          </section>
        </div>

        <div class="content-sidebar">
          <section class="section-card">
            <div class="section-header">
              <div>
                <h2 class="section-title">
                  {{ t("teach.dashboard.alerts.title") }}
                </h2>
              </div>
              <router-link to="/teach/analytics" class="view-all">
                {{ t("teach.dashboard.actions.openAnalytics") }}
              </router-link>
            </div>

            <div v-if="alerts.length" class="alert-list">
              <article
                v-for="item in alerts.slice(0, 4)"
                :key="`${item.type}-${item.occurredAt}`"
                class="alert-item"
              >
                <strong>{{ item.title }}</strong>
                <p>{{ item.summary }}</p>
                <span>{{ formatTime(item.occurredAt) }}</span>
              </article>
            </div>
            <div
              v-else-if="alertsError"
              class="guided-empty guided-empty--error"
            >
              <strong>{{ t("teach.dashboard.errors.statsTitle") }}</strong>
              <p>{{ t("teach.dashboard.errors.alertsDescription") }}</p>
              <button type="button" class="state-action" @click="loadData">
                {{ t("teach.dashboard.actions.retry") }}
              </button>
            </div>
            <div v-else class="guided-empty">
              <strong>{{ t("teach.dashboard.alerts.emptyTitle") }}</strong>
              <p>{{ t("teach.dashboard.alerts.emptyDescription") }}</p>
              <router-link to="/teach/analytics" class="state-link">
                {{ t("teach.dashboard.alerts.emptyAction") }}
              </router-link>
            </div>
          </section>

          <section class="section-card">
            <div class="section-header">
              <div>
                <h2 class="section-title">
                  {{ t("teach.dashboard.timeline.title") }}
                </h2>
              </div>
            </div>

            <div v-if="recentActivity.length" class="activity-timeline">
              <article
                v-for="(item, index) in recentActivity.slice(0, 5)"
                :key="item.id || index"
                class="timeline-item"
              >
                <div class="timeline-dot"></div>
                <div class="timeline-content">
                  <p class="timeline-text">
                    {{ item.title || item.description }}
                  </p>
                  <p
                    v-if="item.title && item.description"
                    class="timeline-meta"
                  >
                    {{ item.description }}
                  </p>
                  <span class="timeline-time">{{
                    formatTime(item.createdAt)
                  }}</span>
                </div>
              </article>
            </div>
            <div
              v-else-if="activityError"
              class="guided-empty guided-empty--error guided-empty--compact"
            >
              <strong>{{ t("teach.dashboard.errors.statsTitle") }}</strong>
              <p>{{ t("teach.dashboard.errors.timelineDescription") }}</p>
              <button type="button" class="state-action" @click="loadData">
                {{ t("teach.dashboard.actions.retry") }}
              </button>
            </div>
            <div v-else class="guided-empty guided-empty--compact">
              <strong>{{ t("teach.dashboard.timeline.emptyTitle") }}</strong>
              <p>{{ t("teach.dashboard.timeline.emptyDescription") }}</p>
              <router-link to="/teach/classes" class="state-link">
                {{ t("teach.dashboard.timeline.emptyAction") }}
              </router-link>
            </div>
          </section>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch } from "vue";
import { useI18n } from "vue-i18n";
import dayjs from "dayjs";
import relativeTime from "dayjs/plugin/relativeTime";
import "dayjs/locale/en";
import "dayjs/locale/zh-cn";
import { BookOpen, Pencil, ArrowRight } from "lucide-vue-next";

import { useAuthStore } from "../../../store/auth";
import http from "../../../api/http";

dayjs.extend(relativeTime);

const auth = useAuthStore();
const { t, locale } = useI18n();
const displayName = computed(
  () =>
    auth.profile?.nickname || auth.profile?.username || t("me.roles.teacher"),
);
const dayjsLocale = computed(() => (locale.value === "zh-CN" ? "zh-cn" : "en"));
const todayLabel = computed(() =>
  new Intl.DateTimeFormat(locale.value === "zh-CN" ? "zh-CN" : "en-US", {
    year: "numeric",
    month: "long",
    day: "numeric",
  }).format(new Date()),
);

const loading = ref(true);
let loadEpoch = 0;
const courses = ref([]);
const pendingReviews = ref([]);
const recentActivity = ref([]);
const alerts = ref([]);
const statsError = computed(
  () =>
    coursesError.value ||
    reviewsError.value ||
    alertsError.value ||
    activityError.value,
);
const coursesError = ref(false);
const reviewsError = ref(false);
const alertsError = ref(false);
const activityError = ref(false);

const primaryReview = computed(() => pendingReviews.value[0] || null);
const secondaryReviews = computed(() => pendingReviews.value.slice(1, 4));
const heroSummaryTitle = computed(() => {
  if (loading.value) return t("common.loading");
  if (statsError.value) return t("teach.dashboard.errors.statsTitle");
  if (pendingReviews.value.length) {
    return t("teach.dashboard.hero.notes.pendingTitle");
  }
  if (alerts.value.length) {
    return t("teach.dashboard.hero.notes.alertTitle");
  }
  return t("teach.dashboard.hero.notes.steadyTitle");
});
const heroSummaryDescription = computed(() => {
  if (loading.value) return t("common.loading");
  if (statsError.value) return t("teach.dashboard.errors.statsDescription");
  if (pendingReviews.value.length) {
    return t("teach.dashboard.hero.notes.pendingDescription", {
      count: pendingReviews.value.length,
    });
  }
  if (alerts.value.length) {
    return t("teach.dashboard.hero.notes.alertDescription", {
      count: alerts.value.length,
    });
  }
  return t("teach.dashboard.hero.notes.steadyDescription");
});

const courseGradients = [
  "#195D92",
  "#1E7A50",
  "#9E3E2F",
  "#7C582B",
];

const getCourseGradient = (index) =>
  courseGradients[index % courseGradients.length];
const getCourseStudentCount = (course) => {
  const raw =
    course?.enrollCount ?? course?.studentCount ?? course?.enrolledCount;
  return raw === null || raw === undefined ? NaN : Number(raw);
};
const formatReviewMeta = (item) =>
  [item?.studentName, item?.courseName || item?.courseTitle]
    .filter(Boolean)
    .join(" · ");
const formatTime = (date) =>
  date ? dayjs(date).locale(dayjsLocale.value).fromNow() : "";
const displayStatValue = (value, isError) =>
  isError || !Number.isFinite(value) || value < 0 ? "—" : String(value);
const heroTasks = computed(() => [
  {
    key: "reviews",
    label: t("teach.dashboard.stats.pendingReviews.label"),
    value: reviewsError.value ? "—" : String(pendingReviews.value.length || 0),
    hint:
      pendingReviews.value.length && primaryReview.value?.assignmentTitle
        ? primaryReview.value.assignmentTitle
        : t("teach.dashboard.stats.pendingReviews.caption"),
  },
  {
    key: "alerts",
    label: t("teach.dashboard.alerts.title"),
    value: alertsError.value ? "—" : String(alerts.value.length || 0),
    hint: alerts.value.length
      ? alerts.value[0].title
      : t("teach.dashboard.alerts.emptyShort"),
  },
  {
    key: "courses",
    label: t("teach.dashboard.stats.activeCourses.label"),
    value: displayStatValue(courses.value.length, coursesError.value),
    hint: t("teach.dashboard.stats.activeCourses.caption"),
  },
]);

const localizeAlertText = (item) => {
  if (item?.type === "ALERT_COMPLETION") {
    return {
      title: t("teach.dashboard.alerts.localized.completionTitle"),
      summary: t("teach.dashboard.alerts.localized.completionSummary"),
    };
  }
  if (item?.type === "ALERT_RISK") {
    return {
      title: t("teach.dashboard.alerts.localized.riskTitle"),
      summary: t("teach.dashboard.alerts.localized.riskSummary"),
    };
  }
  return {
    title: item?.title || t("teach.dashboard.errors.alertFallbackTitle"),
    summary:
      item?.summary || t("teach.dashboard.errors.alertFallbackDescription"),
  };
};

const normalizeAlertItem = (item, index) => {
  const localized = localizeAlertText(item);
  return {
    type: item?.type || `alert-${index}`,
    title: localized.title,
    summary: localized.summary,
    occurredAt: item?.occurredAt || null,
  };
};

const normalizeTeacherActivities = (items) => {
  if (!Array.isArray(items)) {
    return [];
  }
  return items.map((item, index) => {
    const meta = [item.summary, item.courseTitle, item.className]
      .filter(Boolean)
      .join(" · ");
    const pendingSuffix =
      Number(item.pendingCount) > 0
        ? t("teach.dashboard.timeline.pendingSuffix", {
            count: item.pendingCount,
          })
        : "";
    const description = [meta, pendingSuffix].filter(Boolean).join(" · ");
    return {
      id: item.id || `${item.type || "activity"}-${index}`,
      title:
        item.title ||
        item.summary ||
        t("teach.dashboard.timeline.fallbackTitle"),
      description,
      createdAt: item.timestamp || null,
      status: item.status || "",
      link: item.link || "",
    };
  });
};

const authorized = () =>
  Boolean(
    auth.token &&
      auth.profile?.id &&
      ["TEACHER", "ADMIN"].includes(auth.profile.role),
  );
const read = (response) => {
  if (response.data?.code != null && response.data.code !== 0)
    throw new Error("Dashboard request rejected");
  return response.data?.data;
};
const requireList = (value) => {
  if (
    !Array.isArray(value) ||
    !value.every((row) => row && typeof row === "object")
  )
    throw new Error("Dashboard list unavailable");
  return value;
};
const clear = () => {
  courses.value = [];
  pendingReviews.value = [];
  recentActivity.value = [];
  alerts.value = [];
};
const loadData = async () => {
  const epoch = ++loadEpoch;
  clear();
  coursesError.value =
    reviewsError.value =
    alertsError.value =
    activityError.value =
      false;
  if (!authorized()) {
    loading.value = false;
    coursesError.value =
      reviewsError.value =
      alertsError.value =
      activityError.value =
        true;
    return;
  }
  loading.value = true;
  const results = await Promise.allSettled([
    http.get("/api/courses/teaching", { silentHttpError: true }),
    http.get("/api/submissions/pending", {
      params: { size: 20 },
      silentHttpError: true,
    }),
    http.get("/api/stats/teacher/alerts", { silentHttpError: true }),
    http.get("/api/teach/activity", {
      params: { limit: 5 },
      silentHttpError: true,
    }),
  ]);
  if (epoch !== loadEpoch) return;
  const targets = [
    [courses, coursesError, (data) => requireList(data)],
    [pendingReviews, reviewsError, (data) => requireList(data)],
    [
      alerts,
      alertsError,
      (data) => requireList(data?.alerts).map(normalizeAlertItem),
    ],
    [
      recentActivity,
      activityError,
      (data) => normalizeTeacherActivities(requireList(data)),
    ],
  ];
  results.forEach((result, index) => {
    const [target, error, convert] = targets[index];
    try {
      if (result.status !== "fulfilled")
        throw new Error("Dashboard unavailable");
      target.value = convert(read(result.value));
    } catch {
      target.value = [];
      error.value = true;
    }
  });
  loading.value = false;
};
watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.profile?.role,
    () => Boolean(auth.token),
  ],
  loadData,
  { flush: "sync" },
);
onMounted(loadData);
onBeforeUnmount(() => {
  ++loadEpoch;
});
</script>

<style scoped>
.teach-overview {
  min-height: 100dvh;
  font-size: 1rem;
  --color-text: var(--text-primary);
  --color-text-primary: var(--text-primary);
  --color-text-secondary: var(--text-secondary);
  --color-text-muted: var(--text-tertiary);
  --color-surface: var(--surface-1);
}

.teach-overview button,
.teach-overview a {
  min-height: 40px;
}

.teach-overview :is(a, button):focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}

.loading-state {
  padding: 24px;
  color: var(--text-primary);
}

.hero-section {
  display: flex;
  flex-direction: column;
  gap: 16px;
  max-width: 1240px;
  margin: 0 auto;
  padding: 8px 24px 0;
}

.hero-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(320px, 0.75fr);
  align-items: stretch;
  gap: 20px;
  padding: 24px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
}

.hero-copy,
.hero-summary {
  min-width: 0;
  display: grid;
  gap: 12px;
}

.hero-kicker,
.section-eyebrow {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin: 0;
  color: var(--color-seal);
  font-size: var(--font-size-2xs);
  font-weight: 600;
}

.page-title,
.section-title {
  margin: 0;
  font-family: var(--font-serif);
  color: var(--text-primary);
  letter-spacing: -0.015em;
  text-wrap: balance;
}

.page-title {
  font-size: 1.75rem;
  font-weight: 600;
  line-height: 1.25;
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}

.loading-skeleton {
  display: grid;
  gap: 16px;
}

.loading-skeleton__row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.loading-skeleton__card,
.loading-skeleton__panel {
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  background: var(--surface-2);
}

.loading-skeleton__card {
  height: 92px;
}

.loading-skeleton__panel {
  height: 240px;
}

.priority-task__value {
  font-variant-numeric: tabular-nums;
}

.section-title {
  font-size: 1.25rem;
  font-weight: 600;
  line-height: 1.3;
}

.page-subtitle,
.hero-summary__description,
.guided-empty p,
.alert-item p,
.timeline-meta {
  margin: 0;
  color: var(--text-secondary);
  font-size: 0.9rem;
  line-height: 1.62;
}

.hero-alert {
  display: grid;
  gap: 8px;
  max-width: 42rem;
  margin-top: 6px;
  padding: 16px;
  border-radius: var(--radius-md);
  border: 1px solid rgba(var(--color-warning-rgb), 0.34);
  background: var(--color-warning-soft);
  color: var(--text-secondary);
}

.hero-alert strong {
  color: var(--text-primary);
}

.hero-summary {
  align-content: start;
  padding: 16px 20px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-2);
}

.hero-summary__eyebrow {
  color: var(--text-tertiary);
  font-size: var(--font-size-2xs);
  font-weight: 600;
}

.hero-summary__title {
  font-family: var(--font-serif);
  color: var(--text-primary);
  font-size: 1.125rem;
  font-weight: 600;
  line-height: 1.4;
  overflow-wrap: anywhere;
}

.hero-summary__actions,
.section-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.hero-summary__link,
.view-all,
.state-link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 40px;
  padding: 0 14px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  color: var(--color-primary);
  font-size: 0.875rem;
  font-weight: 600;
  text-decoration: none;
  transition:
    border-color var(--transition-fast),
    background-color var(--transition-fast);
}

.hero-summary__link:hover,
.view-all:hover,
.state-link:hover {
  border-color: var(--color-primary);
  background: var(--color-primary-soft);
}

.hero-summary__link--soft,
.view-all--soft {
  color: var(--text-secondary);
}

.content-wrapper {
  display: flex;
  flex-direction: column;
  gap: 16px;
  max-width: 1240px;
  margin: 0 auto;
  padding: 16px 24px 52px;
}

.content-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.3fr) minmax(320px, 0.82fr);
  gap: 16px;
}

.content-main,
.content-sidebar {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.section-card {
  padding: 20px 24px;
  background: var(--surface-1);
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  box-shadow: var(--shadow-1);
  color: var(--text-primary);
}

.section-card--priority {
  background: var(--surface-1);
}

.priority-section {
  overflow: hidden;
}

.section-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}

.guided-empty,
.alert-list,
.activity-timeline,
.review-list,
.context-grid {
  display: grid;
  gap: 12px;
}

.priority-callout,
.context-card,
.review-row,
.alert-item,
.timeline-item {
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-2);
  color: var(--text-primary);
}

.priority-callout,
.review-row,
.timeline-item {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px;
}

.priority-callout__icon,
.review-row__avatar {
  width: 40px;
  height: 40px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-md);
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 600;
}

.priority-callout__copy,
.review-row__copy,
.timeline-content {
  display: grid;
  gap: 4px;
  min-width: 0;
}

.priority-callout__copy small,
.review-row__copy span,
.timeline-time,
.alert-item span {
  color: var(--text-tertiary);
  font-size: 0.8125rem;
}

.priority-callout__copy strong,
.review-row__copy strong,
.timeline-text,
.context-card__copy strong,
.alert-item strong {
  color: var(--text-primary);
}

.priority-callout__copy p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 0.875rem;
  line-height: 1.58;
}

.priority-callout__time,
.review-row__time {
  margin-left: auto;
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
  font-size: 0.8125rem;
  white-space: nowrap;
}

.overview-metrics-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.priority-task {
  display: grid;
  align-content: start;
  gap: 8px;
  padding: 20px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
}

.priority-task__label {
  color: var(--text-tertiary);
  font-size: 0.8125rem;
  font-weight: 600;
}

.priority-task__value {
  font-family: var(--font-serif);
  font-variant-numeric: tabular-nums;
  color: var(--text-primary);
  font-size: 1.75rem;
  font-weight: 600;
  line-height: 1.15;
}

.priority-task__hint {
  color: var(--text-secondary);
  font-size: 0.8125rem;
  line-height: 1.45;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.review-queue {
  display: grid;
  gap: 12px;
}

.review-row--primary {
  border-color: rgba(var(--color-primary-rgb), 0.32);
  background: var(--color-primary-soft);
}

.review-row__end {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.review-row__action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 36px;
  padding: 0 14px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  color: var(--color-primary);
  font-size: 0.8125rem;
  font-weight: 600;
  text-decoration: none;
  white-space: nowrap;
  transition:
    border-color var(--transition-fast),
    background-color var(--transition-fast);
}

.review-row__action:hover {
  border-color: var(--color-primary);
  background: var(--color-primary-soft);
}

.context-grid {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.context-card {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px;
}

.context-card__badge {
  width: 44px;
  height: 44px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-md);
  color: #fff;
}

.context-card__copy {
  display: grid;
  gap: 4px;
  min-width: 0;
}

.context-card__copy span {
  color: var(--text-secondary);
  font-size: 0.875rem;
}

.context-card__link {
  margin-left: auto;
  color: var(--color-primary);
  font-weight: 600;
  text-decoration: none;
}

.alert-item {
  display: grid;
  gap: 8px;
  padding: 16px;
  border-radius: var(--radius-md);
  border: 1px solid rgba(var(--color-warning-rgb), 0.32);
  background: var(--color-warning-soft);
}

.timeline-dot {
  width: 8px;
  height: 8px;
  flex-shrink: 0;
  border-radius: 50%;
  background: var(--color-primary);
}

.timeline-meta {
  font-size: 0.875rem;
}

.guided-empty {
  justify-items: start;
  padding: 20px;
  border-radius: var(--radius-md);
  border: 1px dashed var(--border-strong);
  background: var(--surface-2);
}

.guided-empty strong {
  color: var(--text-primary);
}

.guided-empty--compact {
  min-height: 0;
}

.guided-empty--error {
  border: 1px solid rgba(var(--color-danger-rgb), 0.32);
  background: var(--color-danger-soft);
}

.guided-empty--error strong {
  color: var(--color-seal);
}

.guided-empty--error p {
  color: var(--text-secondary);
}

.hero-alert__action,
.state-action {
  width: fit-content;
  min-height: 40px;
  padding: 0 16px;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-primary);
  background: var(--color-primary);
  color: var(--text-inverse);
  font-weight: 600;
  cursor: pointer;
  transition:
    background-color var(--transition-fast),
    transform 120ms var(--ease-standard);
}

.hero-alert__action:hover,
.state-action:hover {
  background: var(--color-primary-hover);
}

.hero-alert__action:active,
.state-action:active {
  transform: scale(0.96);
}

@media (max-width: 1080px) {
  .page-title {
    font-size: 1.5rem;
  }

  .section-title {
    font-size: 1.15rem;
  }

  .hero-grid,
  .overview-metrics-row,
  .content-grid {
    grid-template-columns: 1fr;
  }

  .context-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .hero-section,
  .content-wrapper {
    padding-left: 16px;
    padding-right: 16px;
  }

  .hero-grid,
  .section-card {
    padding: 18px;
  }

  .priority-callout,
  .review-row,
  .timeline-item,
  .context-card,
  .section-header {
    flex-direction: column;
    align-items: flex-start;
  }

  .review-row__end {
    margin-left: 0;
    width: 100%;
    justify-content: space-between;
  }

  .priority-callout__time,
  .review-row__time,
  .context-card__link {
    margin-left: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .hero-summary__link,
  .view-all,
  .state-link,
  .hero-alert__action,
  .state-action {
    transition: none;
  }
}
</style>
