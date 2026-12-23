<template>
  <div class="activity-log-page">
    <section class="page-header">
      <div class="header-content">
        <div class="header-copy">
          <p class="header-kicker">
            {{ t("teachActivityLogPage.hero.kicker") }}
          </p>
          <h1 class="page-title">
            <List class="title-icon" :size="20" />
            {{ t("teachActivityLogPage.hero.title") }}
          </h1>
          <p class="page-subtitle">
            {{ t("teachActivityLogPage.hero.subtitle") }}
          </p>
          <div
            class="header-metrics"
            :aria-label="t('teachActivityLogPage.hero.metricsAria')"
          >
            <span>{{
              t("teachActivityLogPage.hero.classCount", {
                count: optionsError || optionsLoading ? "—" : classList.length,
              })
            }}</span>
            <span>{{
              t("teachActivityLogPage.hero.courseCount", {
                count: optionsError || optionsLoading ? "—" : courseList.length,
              })
            }}</span>
            <span>{{ scopeSummary }}</span>
          </div>
        </div>
      </div>
    </section>

    <section class="filters-card" :class="{ 'is-all-mode': viewAllMode }">
      <div class="filters-copy">
        <span class="section-eyebrow">{{
          t("teachActivityLogPage.filters.eyebrow")
        }}</span>
        <h2 class="section-title">
          {{ t("teachActivityLogPage.filters.title") }}
        </h2>
        <p class="section-description">
          {{ t("teachActivityLogPage.filters.description") }}
        </p>
        <div class="filter-actions">
          <button
            type="button"
            class="filter-action is-primary"
            :disabled="!hasSelection || loading"
            @click="loadAllLogs"
          >
            {{ t("common.refresh") }}
          </button>
          <button type="button" class="filter-action" @click="resetFilters">
            {{ t("teachActivityLogPage.actions.reset") }}
          </button>
        </div>
      </div>

      <div class="filters-grid">
        <label class="filter-field">
          <span>{{ t("teachActivityLogPage.filters.classPlaceholder") }}</span>
          <el-select
            v-model="filters.classId"
            fit-input-width
            popper-class="activity-filter-popper"
            :aria-label="t('teachActivityLogPage.filters.classPlaceholder')"
            :placeholder="t('teachActivityLogPage.filters.classPlaceholder')"
            clearable
            @change="refreshLogs"
          >
            <el-option
              v-for="cls in classList"
              :key="cls.id"
              :label="cls.name"
              :value="cls.id"
            />
          </el-select>
        </label>
        <label class="filter-field">
          <span>{{ t("teachActivityLogPage.filters.coursePlaceholder") }}</span>
          <el-select
            v-model="filters.courseId"
            fit-input-width
            popper-class="activity-filter-popper"
            :aria-label="t('teachActivityLogPage.filters.coursePlaceholder')"
            :placeholder="t('teachActivityLogPage.filters.coursePlaceholder')"
            clearable
            @change="refreshLogs"
          >
            <el-option
              v-for="course in courseList"
              :key="course.id"
              :label="course.title"
              :value="course.id"
            />
          </el-select>
        </label>
        <label class="filter-field">
          <span>{{ t("teachActivityLogPage.filters.typePlaceholder") }}</span>
          <el-select
            v-model="filters.type"
            fit-input-width
            popper-class="activity-filter-popper"
            :aria-label="t('teachActivityLogPage.filters.typePlaceholder')"
            :placeholder="t('teachActivityLogPage.filters.typePlaceholder')"
            clearable
            @change="refreshLogs"
          >
            <el-option
              :label="t('teachActivityLogPage.activityTypes.submission')"
              value="SUBMISSION"
            />
            <el-option
              :label="t('teachActivityLogPage.activityTypes.member')"
              value="MEMBER"
            />
            <el-option
              :label="t('teachActivityLogPage.activityTypes.course')"
              value="COURSE"
            />
            <el-option
              :label="t('teachActivityLogPage.activityTypes.system')"
              value="SYSTEM"
            />
          </el-select>
        </label>
        <label class="filter-field date-field">
          <span>{{ t("teachActivityLogPage.filters.dateRange") }}</span>
          <el-date-picker
            v-model="dateRange"
            class="date-range-picker"
            type="daterange"
            popper-class="activity-date-popper"
            :popper-options="{
              modifiers: [
                {
                  name: 'preventOverflow',
                  options: { altAxis: true, padding: 12 },
                },
              ],
            }"
            value-format="YYYY-MM-DD"
            unlink-panels
            :start-placeholder="
              t('teachActivityLogPage.filters.startPlaceholder')
            "
            :end-placeholder="t('teachActivityLogPage.filters.endPlaceholder')"
            :aria-label="t('teachActivityLogPage.filters.dateRange')"
            @change="handleDateRangeChange"
          />
        </label>
      </div>
    </section>

    <p class="scope-hint">
      {{ t("teachActivityLogPage.contract.scopeRequired") }}
      {{ t("teachActivityLogPage.contract.localTime") }}
    </p>
    <div v-if="optionsError" role="alert">
      <p>{{ t("teachActivityLogPage.contract.optionsFailed") }}</p>
      <button type="button" class="filter-action" @click="loadOptions">
        {{ t("common.retry") }}
      </button>
    </div>
    <section class="activity-list-card">
      <div class="list-header">
        <div>
          <span class="section-eyebrow">{{
            t("teachActivityLogPage.list.eyebrow")
          }}</span>
          <h2 class="section-title">
            {{ t("teachActivityLogPage.list.title") }}
          </h2>
        </div>
        <div class="list-header-meta">
          <span class="list-chip">
            {{
              hasSelection || viewAllMode
                ? t("teachActivityLogPage.list.recordCount", {
                    count: total ?? "—",
                  })
                : t("teachActivityLogPage.list.waiting")
            }}
          </span>
        </div>
      </div>

      <div v-if="loading" class="loading-state">
        <div v-for="i in 5" :key="i" class="skeleton-item"></div>
      </div>

      <div
        v-else-if="loadError"
        class="empty-state empty-state--error"
        role="alert"
      >
        <FileMinus :size="20" />
        <h3>{{ t("teachActivityLogPage.empty.errorTitle") }}</h3>
        <p>{{ t("teachActivityLogPage.empty.errorDescription") }}</p>
        <el-button type="primary" @click="loadLogs">
          {{ t("teachActivityLogPage.empty.retry") }}
        </el-button>
      </div>

      <div v-else-if="logs.length" class="activity-list" role="list">
        <article
          v-for="log in logs"
          :key="log.id"
          class="activity-item"
          :class="getImportanceClass(log.importance)"
          role="listitem"
        >
          <div class="activity-icon" :class="getTypeClass(log.activityType)">
            <el-icon>
              <component :is="getTypeIcon(log.activityType)" />
            </el-icon>
          </div>
          <div class="activity-content">
            <div class="activity-topline">
              <span
                class="activity-badge"
                :class="getTypeClass(log.activityType)"
              >
                {{ getTypeLabel(log.activityType) }}
              </span>
              <span class="activity-time">{{
                formatTime(log.occurredAt)
              }}</span>
            </div>
            <div class="activity-header">
              <h3 class="activity-title">{{ log.title }}</h3>
            </div>
            <p class="activity-summary">{{ log.summary }}</p>
            <div class="activity-meta">
              <span v-if="log.className" class="meta-item">
                <GraduationCap :size="16" />
                {{ log.className }}
              </span>
              <button
                v-if="knownCourse(log.courseId)"
                type="button"
                class="filter-action"
                @click="openCourse(log.courseId)"
              >
                {{ log.courseTitle }}
              </button>
              <span v-else-if="log.courseTitle" class="meta-item">
                <BookOpen :size="16" />
                {{ log.courseTitle }}
              </span>
              <span v-if="log.userName" class="meta-item">
                <User :size="16" />
                {{ log.userName }}
              </span>
            </div>
          </div>
        </article>
      </div>

      <div v-else class="empty-state">
        <FileMinus :size="20" />
        <h3>
          {{
            hasSelection
              ? t("teachActivityLogPage.empty.selectedTitle")
              : t("teachActivityLogPage.empty.defaultTitle")
          }}
        </h3>
        <p>
          {{
            hasSelection
              ? t("teachActivityLogPage.empty.selectedDescription")
              : t("teachActivityLogPage.empty.defaultDescription")
          }}
        </p>
        <div class="empty-actions">
          <button
            type="button"
            class="filter-action is-primary"
            :disabled="!hasSelection || loading"
            @click="loadAllLogs"
          >
            {{ t("common.refresh") }}
          </button>
          <button type="button" class="filter-action" @click="resetFilters">
            {{ t("teachActivityLogPage.actions.reset") }}
          </button>
        </div>
      </div>

      <div v-if="total > pageSize" class="pagination-wrapper">
        <el-pagination
          v-model:current-page="currentPage"
          :page-size="pageSize"
          :total="total"
          layout="prev, pager, next"
          @current-change="loadLogs"
        />
      </div>
    </section>
  </div>
</template>

<script setup>
import { ref, onMounted, onBeforeUnmount, computed, watch } from "vue";
import { useRouter } from "vue-router";
import { useAuthStore } from "@/store/auth";
import { useI18n } from "vue-i18n";
import http from "@/api/http";
import dayjs from "dayjs";
import relativeTime from "dayjs/plugin/relativeTime";
import "dayjs/locale/zh-cn";
import {
  List,
  GraduationCap,
  BookOpen,
  User,
  FileMinus,
  FileText,
  Settings,
  Bell,
} from "lucide-vue-next";

dayjs.extend(relativeTime);

const { t, locale } = useI18n();
const auth = useAuthStore(),
  router = useRouter();
let epoch = 0,
  requestVersion = 0,
  optionsVersion = 0,
  disposed = false;
const current = (scope) =>
  !disposed &&
  scope === epoch &&
  auth.isAuthenticated &&
  ["TEACHER", "ADMIN"].includes(auth.profile?.role);
const optionsError = ref(false),
  optionsLoading = ref(false);
const knownCourse = (id) =>
  current(epoch) &&
  courseList.value.some((course) => String(course.id) === String(id));
const openCourse = (id) => {
  if (knownCourse(id)) router.push(`/teach/courses/${Number(id)}/sections`);
};

// State
const loading = ref(false);
const logs = ref([]);
const classList = ref([]);
const courseList = ref([]);
const total = ref(0);
const currentPage = ref(1);
const pageSize = ref(10);
const dateRange = ref([]);
const loadError = ref(false);
const viewAllMode = ref(false);

const filters = ref({
  classId: null,
  courseId: null,
  type: null,
  start: null,
  end: null,
});

const hasSelection = computed(() =>
  Boolean(filters.value.classId || filters.value.courseId),
);

const scopeSummary = computed(() => {
  if (viewAllMode.value) {
    return t("teachActivityLogPage.hero.allScope");
  }
  if (hasSelection.value) {
    return t("teachActivityLogPage.hero.filteredScope");
  }
  return t("teachActivityLogPage.hero.waitingScope");
});

// Format time
const formatTime = (date) =>
  date
    ? dayjs(date)
        .locale(locale.value.startsWith("zh") ? "zh-cn" : "en")
        .fromNow()
    : "-";

// Get type icon
const getTypeIcon = (type) => {
  const icons = {
    SUBMISSION: FileText,
    MEMBER: User,
    COURSE: BookOpen,
    SYSTEM: Bell,
  };
  return icons[type] || Settings;
};

const getTypeLabel = (type) => {
  const labels = {
    SUBMISSION: t("teachActivityLogPage.activityTypes.submission"),
    MEMBER: t("teachActivityLogPage.activityTypes.member"),
    COURSE: t("teachActivityLogPage.activityTypes.course"),
    SYSTEM: t("teachActivityLogPage.activityTypes.system"),
  };
  return labels[type] || t("teachActivityLogPage.activityTypes.default");
};

// Get type class
const getTypeClass = (type) => `type-${(type || "default").toLowerCase()}`;

// Get importance class
const getImportanceClass = (importance) => {
  if (importance >= 3) return "importance-high";
  if (importance >= 2) return "importance-medium";
  return "";
};

// Handle date range change
const handleDateRangeChange = () => {
  if (dateRange.value?.length === 2) {
    filters.value.start = dayjs(dateRange.value[0])
      .startOf("day")
      .format("YYYY-MM-DDTHH:mm:ss.SSS");
    filters.value.end = dayjs(dateRange.value[1])
      .endOf("day")
      .format("YYYY-MM-DDTHH:mm:ss.SSS");
  } else {
    filters.value.start = null;
    filters.value.end = null;
  }
  refreshLogs();
};

const refreshLogs = () => {
  viewAllMode.value = false;
  currentPage.value = 1;
  loadLogs();
};

const resetFilters = () => {
  filters.value = {
    classId: null,
    courseId: null,
    type: null,
    start: null,
    end: null,
  };
  dateRange.value = [];
  viewAllMode.value = false;
  logs.value = [];
  total.value = null;
  loadError.value = false;
  currentPage.value = 1;
  requestVersion++;
  loading.value = false;
};

const loadAllLogs = () => {
  if (hasSelection.value) void loadLogs();
};

// Load activity logs
const loadLogs = async () => {
  const scope = epoch,
    request = ++requestVersion;
  if (!current(scope) || !hasSelection.value) {
    logs.value = [];
    total.value = 0;
    loadError.value = false;
    loading.value = false;
    return;
  }
  loading.value = true;
  logs.value = [];
  total.value = null;
  loadError.value = false;
  try {
    const params = {
      page: currentPage.value,
      size: pageSize.value,
      ...filters.value,
    };
    // Remove null values
    Object.keys(params).forEach((key) => {
      if (params[key] === null || params[key] === undefined) {
        delete params[key];
      }
    });

    const { data } = await http.get("/api/teach/activity/logs", {
      params,
      silentHttpError: true,
    });
    if (!current(scope) || request !== requestVersion) return;
    if (
      !Array.isArray(data.data?.records) ||
      !Number.isInteger(data.data?.total) ||
      data.data.total < 0
    )
      throw new Error("Invalid activity page");
    logs.value = data.data.records;
    total.value = data.data.total;
    const last = Math.max(1, Math.ceil(total.value / pageSize.value));
    if (currentPage.value > last) {
      currentPage.value = last;
      await loadLogs();
    }
  } catch {
    if (!current(scope) || request !== requestVersion) return;
    logs.value = [];
    total.value = null;
    loadError.value = true;
  } finally {
    if (current(scope) && request === requestVersion) loading.value = false;
  }
};

const loadOptions = async () => {
  const scope = epoch,
    request = ++optionsVersion;
  if (!current(scope)) return;
  optionsLoading.value = true;
  optionsError.value = false;
  const results = await Promise.allSettled([
    http.get("/api/classes/teaching", { silentHttpError: true }),
    http.get("/api/courses/teaching", { silentHttpError: true }),
  ]);
  if (!current(scope) || request !== optionsVersion) return;
  const lists = results.map((result) =>
    result.status === "fulfilled" && Array.isArray(result.value?.data?.data)
      ? result.value.data.data
      : null,
  );
  classList.value = lists[0] || [];
  courseList.value = lists[1] || [];
  optionsError.value = lists.some((value) => value === null);
  optionsLoading.value = false;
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
    requestVersion++;
    optionsVersion++;
    resetFilters();
    classList.value = [];
    courseList.value = [];
    optionsError.value = false;
    optionsLoading.value = false;
    if (auth.isAuthenticated) void loadOptions();
  },
  { flush: "sync" },
);
onMounted(() => {
  if (auth.isAuthenticated) void loadOptions();
});
onBeforeUnmount(() => {
  disposed = true;
  epoch++;
  requestVersion++;
  optionsVersion++;
});
</script>

<style scoped>
.activity-log-page {
  font-size: 1rem;
  padding: 20px 24px 40px;
  max-width: 1200px;
  margin: 0 auto;
}

.page-header {
  margin-bottom: 16px;
  border-radius: var(--radius-card);
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
  position: relative;
}

.page-header::after {
  display: none;
}

.header-content {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
  padding: 20px 24px;
}

.header-kicker {
  margin: 0 0 4px;
  color: var(--color-seal);
  font-size: var(--font-size-2xs);
  font-weight: 600;
}

.page-title {
  display: flex;
  align-items: center;
  gap: 12px;
  font-family: var(--font-serif);
  font-size: 1.75rem;
  font-weight: 600;
  letter-spacing: -0.015em;
  color: var(--text-primary);
  margin: 0 0 4px;
}

.title-icon {
  color: var(--color-primary);
}

.page-subtitle {
  max-width: 42rem;
  color: var(--color-text-secondary);
  margin: 0;
  line-height: 1.5;
}

.header-metrics {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 10px;
}

.header-metrics span {
  display: inline-flex;
  align-items: center;
  min-height: 32px;
  padding: 0 12px;
  border-radius: var(--radius-base);
  background: rgba(var(--color-primary-rgb), 0.08);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  color: var(--color-primary);
  font-size: 0.78rem;
  font-weight: 700;
}

.header-highlight {
  padding: 16px;
  border-radius: var(--radius-lg);
  background: rgba(var(--color-primary-rgb), 0.08);
  border: 1px solid rgba(191, 216, 236, 0.16);
  backdrop-filter: blur(18px);
  color: #f5fbff;
}

.highlight-label {
  display: inline-block;
  margin-bottom: 10px;
  color: rgba(219, 236, 250, 0.72);
  font-size: 0.75rem;
  letter-spacing: 0;
  text-transform: none;
}

.highlight-value {
  display: block;
  font-family: var(--font-heading);
  font-size: 2.3rem;
  line-height: 1;
}

.highlight-text {
  margin: 10px 0 14px;
  color: rgba(231, 241, 250, 0.84);
  line-height: 1.65;
}

@media (prefers-reduced-transparency: reduce) {
  .filters-card,
  .header-highlight {
    -webkit-backdrop-filter: none;
    backdrop-filter: none;
  }

  .filters-card {
    background: var(--color-surface);
  }

  .header-highlight {
    background: #174a68;
    border-color: rgba(191, 216, 236, 0.32);
  }
}

.highlight-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.highlight-tag {
  padding: 8px 12px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.12);
  color: rgba(240, 248, 255, 0.88);
  font-size: 0.82rem;
  font-weight: 600;
}

.filters-card {
  display: grid;
  grid-template-columns: minmax(230px, 0.62fr) minmax(0, 1.8fr);
  gap: 16px;
  border-radius: var(--radius-card);
  padding: 20px;
  margin-bottom: 16px;
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
}

.filters-card.is-all-mode {
  border-color: var(--border-strong);
  box-shadow: var(--shadow-1);
}

.filters-copy {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.filter-actions,
.empty-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 14px;
}

.filter-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 36px;
  padding: 0 16px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-default);
  background: var(--surface-2);
  color: var(--text-secondary);
  font-size: 0.8125rem;
  font-weight: 600;
  cursor: pointer;
  transition:
    border-color var(--transition-fast),
    background-color var(--transition-fast),
    color var(--transition-fast),
    transform 120ms var(--ease-standard);
}

.filter-action:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
  background: var(--color-primary-soft);
}

.filter-action:active {
  transform: scale(0.96);
}

.filter-action.is-primary {
  background: var(--color-primary);
  border-color: var(--color-primary);
  color: var(--text-inverse);
}

.filters-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(150px, 1fr));
  gap: 16px;
  align-items: end;
}

.filter-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.filter-field > span {
  color: var(--text-tertiary);
  font-size: 0.75rem;
  font-weight: 600;
}

.filter-field :deep(.el-select__wrapper),
.filter-field :deep(.el-input__wrapper) {
  min-height: 44px;
  border-radius: var(--radius-md);
  background: var(--surface-1);
  box-shadow: inset 0 0 0 1px var(--border-default);
}

.filter-field :deep(.el-select__wrapper.is-focused),
.filter-field :deep(.el-input__wrapper.is-focus) {
  box-shadow:
    inset 0 0 0 1px var(--color-primary),
    var(--focus-ring);
}

.filters-grid .el-select,
.filters-grid .el-date-editor {
  width: 100%;
}

.date-field {
  grid-column: 1 / -1;
}

:global(.date-range-picker) {
  width: 100%;
}

:global(.date-range-picker.el-input__wrapper),
:global(.date-range-picker.ep-input__wrapper),
:global(.date-range-picker.el-range-editor),
:global(.date-range-picker.ep-range-editor) {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  padding: 0 14px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-default) !important;
  background: var(--surface-1) !important;
  box-shadow: none !important;
}

:global(.date-range-picker .el-range-input),
:global(.date-range-picker .ep-range-input) {
  min-width: 0;
  height: 100%;
  border: 0 !important;
  outline: 2px solid transparent;
  appearance: none;
  background: transparent;
  box-shadow: none !important;
  color: var(--color-text);
  font-size: 0.92rem;
  text-align: left;
}

:global(.date-range-picker .el-range-input::placeholder),
:global(.date-range-picker .ep-range-input::placeholder) {
  color: var(--color-text-muted);
  opacity: 1;
}

:global(.date-range-picker .el-range-separator),
:global(.date-range-picker .ep-range-separator) {
  flex: 0 0 auto;
  min-width: 24px;
  padding: 0 6px;
  color: var(--color-text-muted);
  font-size: 0.86rem;
  line-height: 1;
  text-align: center;
}

:global(.date-range-picker .el-range__icon),
:global(.date-range-picker .ep-range__icon),
:global(.date-range-picker .el-range__close-icon),
:global(.date-range-picker .ep-range__close-icon) {
  color: rgba(var(--color-primary-rgb), 0.62);
}

:global(.activity-date-popper) {
  border-radius: var(--radius-lg) !important;
  overflow: hidden;
  border: 1px solid rgba(99, 125, 149, 0.14) !important;
  box-shadow: var(--shadow-lg) !important;
}

:global(.activity-date-popper .el-date-range-picker__content),
:global(.activity-date-popper .ep-date-range-picker__content) {
  padding: 18px;
}

:global(.activity-date-popper .el-date-table td.in-range .el-date-table-cell),
:global(.activity-date-popper .ep-date-table td.in-range .ep-date-table-cell) {
  background: rgba(var(--color-primary-rgb), 0.08);
}

:global(
  .activity-date-popper
    .el-date-table
    td.current:not(.disabled)
    .el-date-table-cell__text
),
:global(
  .activity-date-popper
    .ep-date-table
    td.current:not(.disabled)
    .ep-date-table-cell__text
) {
  background: var(--color-primary);
}

.section-eyebrow {
  display: inline-block;
  color: var(--color-text-muted);
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0;
  text-transform: none;
}

.section-title {
  margin: 0;
  color: var(--color-text);
  font-size: 1.55rem;
}

.section-description {
  margin: 0;
  color: var(--color-text-secondary);
  line-height: 1.7;
}

.activity-list-card {
  border-radius: var(--radius-card);
  padding: 20px;
  border: 1px solid var(--border-default);
  background: var(--surface-1);
  box-shadow: var(--shadow-1);
}

.list-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 18px;
}

.list-header-meta {
  display: flex;
  align-items: center;
  gap: 12px;
}

.list-chip {
  padding: 8px 12px;
  border-radius: var(--radius-pill);
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-size: 0.8125rem;
  font-variant-numeric: tabular-nums;
  font-weight: 600;
}

.loading-state {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.skeleton-item {
  height: 96px;
  border-radius: var(--radius-md);
  background: linear-gradient(
    90deg,
    var(--surface-2) 25%,
    var(--surface-3) 50%,
    var(--surface-2) 75%
  );
  background-size: 200% 100%;
  animation: shimmer 1.5s infinite;
}

@keyframes shimmer {
  0% {
    background-position: 200% 0;
  }

  100% {
    background-position: -200% 0;
  }
}

.activity-list {
  position: relative;
  display: grid;
  gap: 16px;
  padding-left: 20px;
}

.activity-list::before {
  content: "";
  position: absolute;
  top: 8px;
  bottom: 8px;
  left: 10px;
  width: 2px;
  border-radius: 999px;
  background: var(--border-default);
}

.activity-item {
  position: relative;
  display: flex;
  gap: 16px;
  padding: 16px 20px;
  background: var(--surface-2);
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  transition:
    box-shadow var(--transition-fast),
    border-color var(--transition-fast);
}

.activity-item::before {
  content: "";
  position: absolute;
  left: -15px;
  top: 30px;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--color-primary);
  border: 2px solid var(--surface-1);
}

.activity-item:hover {
  box-shadow: var(--shadow-1);
  border-color: var(--border-strong);
}

.activity-item.importance-high {
  border-color: rgba(var(--color-danger-rgb), 0.28);
  border-color: var(--color-seal);
  background: var(--surface-2);
}

.activity-item.importance-medium {
  border-color: rgba(var(--color-primary-rgb), 0.24);
  border-color: var(--color-primary);
  background: var(--surface-2);
}

.activity-icon {
  width: 52px;
  height: 52px;
  border-radius: var(--radius-card);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  color: #fff;
  box-shadow: 0 16px 26px rgba(32, 44, 62, 0.16);
}

.activity-icon.type-submission {
  background: linear-gradient(
    135deg,
    rgba(42, 72, 108, 0.96) 0%,
    rgba(95, 130, 176, 0.92) 100%
  );
}

.activity-icon.type-member {
  background: linear-gradient(
    135deg,
    rgba(33, 126, 118, 0.96) 0%,
    rgba(88, 178, 162, 0.92) 100%
  );
}

.activity-icon.type-course {
  background: linear-gradient(
    135deg,
    rgba(182, 125, 70, 0.96) 0%,
    rgba(232, 173, 106, 0.9) 100%
  );
}

.activity-icon.type-system {
  background: linear-gradient(
    135deg,
    rgba(120, 92, 184, 0.92) 0%,
    rgba(189, 153, 255, 0.88) 100%
  );
}

.activity-icon.type-default {
  background: linear-gradient(
    135deg,
    rgba(100, 116, 139, 0.96) 0%,
    rgba(148, 163, 184, 0.9) 100%
  );
}

.activity-content {
  flex: 1;
  min-width: 0;
}

.activity-topline {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.activity-badge {
  display: inline-flex;
  align-items: center;
  padding: 8px 12px;
  border-radius: 999px;
  background: rgba(48, 71, 98, 0.08);
  color: var(--color-primary);
  font-size: 0.78rem;
  font-weight: 700;
}

.activity-badge.type-member {
  background: rgba(33, 126, 118, 0.12);
  color: #217e76;
}

.activity-badge.type-course {
  background: rgba(182, 125, 70, 0.12);
  color: #8f5b22;
}

.activity-badge.type-system {
  background: rgba(120, 92, 184, 0.12);
  color: #6d4cb5;
}

.activity-badge.type-submission {
  background: rgba(42, 72, 108, 0.12);
  color: #2a486c;
}

.activity-header {
  margin-bottom: 8px;
}

.activity-title {
  font-size: 1rem;
  font-weight: 600;
  color: var(--color-text);
  margin: 0;
}

.activity-time {
  font-size: 0.8rem;
  color: var(--color-text-muted);
  white-space: nowrap;
}

.activity-summary {
  font-size: 0.92rem;
  color: var(--color-text-secondary);
  margin: 0 0 14px;
  line-height: 1.7;
}

.activity-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.meta-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border-radius: 999px;
  background: rgba(245, 250, 255, 0.94);
  border: var(--glass-border);
  font-size: 0.8rem;
  color: var(--color-text-muted);
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 60px 20px;
  border-radius: var(--radius-card);
  background: var(--surface-2);
  border: 1px dashed var(--border-strong);
  color: var(--text-secondary);
}

.empty-state h3 {
  margin: 16px 0 8px;
  color: var(--color-text);
}

.empty-state p {
  margin: 0;
  color: var(--color-text-secondary);
  line-height: 1.7;
}

.empty-actions {
  justify-content: center;
}

.pagination-wrapper {
  display: flex;
  justify-content: center;
  margin-top: 24px;
  padding-top: 24px;
  border-top: 1px solid rgba(var(--color-primary-rgb), 0.1);
}

[data-theme="dark"] .page-header {
  background: var(--color-bg-surface, rgba(15, 23, 42, 0.96));
}

[data-theme="dark"] .filters-card,
[data-theme="dark"] .activity-list-card,
[data-theme="dark"] .activity-item {
  background: rgba(15, 23, 42, 0.84);
  border-color: rgba(148, 163, 184, 0.14);
}

[data-theme="dark"] .activity-item.importance-high {
  background: linear-gradient(
    180deg,
    rgba(63, 22, 22, 0.68) 0%,
    rgba(44, 21, 21, 0.84) 100%
  );
}

[data-theme="dark"] .activity-item.importance-medium {
  background: linear-gradient(
    180deg,
    rgba(76, 50, 18, 0.68) 0%,
    rgba(50, 35, 15, 0.84) 100%
  );
}

[data-theme="dark"] .highlight-tag,
[data-theme="dark"] .meta-item,
[data-theme="dark"] .list-chip {
  background: rgba(255, 255, 255, 0.08);
  border-color: rgba(148, 163, 184, 0.14);
  color: rgba(226, 232, 240, 0.88);
}

[data-theme="dark"] .filter-field :deep(.el-select__wrapper),
[data-theme="dark"] .filter-field :deep(.el-input__wrapper) {
  background: rgba(15, 23, 42, 0.72);
  border-color: rgba(148, 163, 184, 0.14);
  color: rgba(226, 232, 240, 0.92);
}

@media (max-width: 768px) {
  .activity-log-page {
    padding: 16px;
  }

  .header-content,
  .filters-card,
  .filters-grid {
    grid-template-columns: 1fr;
  }

  .date-field {
    grid-column: auto;
  }

  .activity-item {
    flex-direction: column;
  }

  .activity-topline,
  .list-header {
    flex-direction: column;
    align-items: flex-start;
  }
}

.activity-log-page {
  color: var(--text-primary);
}
.page-header,
.filters-card,
.activity-list-card {
  background: var(--surface-1);
  border-color: var(--border-light);
}
.scope-hint {
  color: var(--text-secondary);
}
.filter-field :deep(.el-select__wrapper) {
  background: var(--surface-2) !important;
  min-height: 2.75rem !important;
}
.filter-field :deep(.el-select__selected-item) {
  color: var(--text-primary) !important;
}
.filter-field :deep(.el-select__selected-item),
.filter-field :deep(.el-range-input),
.filter-field :deep(.el-range-separator) {
  font-size: 0.875rem !important;
}
.filter-field :deep(.el-select__input-wrapper.is-hidden) {
  position: absolute;
  inset: 0;
  display: block !important;
  visibility: visible !important;
  z-index: 1;
  width: 100%;
  height: 100%;
  opacity: 0;
  pointer-events: none;
}
.filter-field :deep(.el-select__input-wrapper.is-hidden .el-select__input) {
  width: 100%;
  height: 100%;
  opacity: 0;
  pointer-events: auto;
}
button:focus-visible {
  outline: 3px solid var(--primary);
  outline-offset: 3px;
}
@media (prefers-reduced-motion: reduce) {
  *,
  *::before,
  *::after {
    animation: none !important;
    transition: none !important;
  }
}

.activity-log-page,
.filters-grid,
.filter-field,
.activity-list {
  min-width: 0;
  box-sizing: border-box;
}
.activity-log-page {
  max-width: 100%;
}
.activity-log-page :deep(.date-range-picker) {
  width: 100%;
  max-width: 100%;
  min-width: 0;
  box-sizing: border-box;
  background: var(--surface-2) !important;
  min-height: 2.75rem;
}
.activity-log-page :deep(.date-range-picker .el-range-input) {
  color: var(--text-primary);
}
.activity-meta,
.activity-header,
.activity-summary {
  min-width: 0;
  overflow-wrap: anywhere;
}
.filter-action {
  min-height: 44px;
  max-width: 100%;
  white-space: normal;
  overflow-wrap: anywhere;
  background: var(--surface-2);
  color: var(--text-primary);
}
.header-metrics > span,
.filter-field > span,
.section-eyebrow {
  color: var(--text-secondary);
}
:global(.activity-date-popper .el-date-range-picker__content) {
  background: var(--surface-1);
  color: var(--text-primary);
}
:global(.activity-date-popper .el-date-range-picker) {
  width: min(40rem, calc(100vw - 24px));
}
:global(.activity-date-popper .el-picker-panel__body) {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(18rem, 100%), 1fr));
  min-width: 0;
  max-height: calc(100dvh - 48px);
  overflow-y: auto;
}
:global(.activity-date-popper .el-date-range-picker__content) {
  display: block;
  width: 100%;
  min-width: 0;
  padding: 0.75rem;
}
:global(.activity-date-popper .el-date-range-picker__header) {
  height: auto;
  min-height: 2.5rem;
}
:global(.activity-date-popper .el-date-range-picker__header > div) {
  margin: 0 2rem;
}
:global(.activity-date-popper .el-date-range-picker__header-label) {
  font-size: 1rem;
  line-height: 1.5;
  color: var(--text-primary);
}
:global(.activity-date-popper .el-picker-panel__icon-btn) {
  color: var(--text-secondary);
  min-width: 1.5rem;
  min-height: 1.5rem;
}
:global(.activity-date-popper .el-date-table),
:global(.activity-date-popper .el-date-table th) {
  font-size: 0.75rem !important;
}
:global(.activity-date-popper .el-date-table td) {
  width: auto !important;
  height: 2.75rem !important;
}
:global(.activity-date-popper .el-date-table-cell) {
  height: 2.75rem;
}
:global(.activity-date-popper .el-date-table td .el-date-table-cell__text) {
  width: min(2rem, 100%);
  height: 2rem;
  line-height: 2rem;
  white-space: nowrap;
}
:global(.activity-filter-popper) {
  max-width: calc(100vw - 24px);
  box-sizing: border-box;
}
:global(.activity-filter-popper .el-select-dropdown) {
  min-width: 0 !important;
  max-width: 100%;
  box-sizing: border-box;
}
:global(.activity-filter-popper .el-select-dropdown__item) {
  white-space: normal;
  overflow-wrap: anywhere;
  font-size: 0.875rem !important;
  line-height: 1.5 !important;
}

.activity-item,
.activity-item.importance-high,
.activity-item.importance-medium {
  background: var(--surface-2);
}
.activity-meta .filter-action {
  border-radius: var(--radius-base);
  padding: 0.75rem;
  text-align: start;
  justify-content: flex-start;
}
</style>
