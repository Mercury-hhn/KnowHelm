<template>
  <AdminPageShell
    compact
    :badge="heroBadge"
    :kicker="t('admin.coursesPage.hero.kicker')"
    :title="t('admin.coursesPage.hero.title')"
    :description="t('admin.coursesPage.hero.description')"
  >
    <div class="admin-courses-page">
      <section class="control-shell admin-control-shell">
        <div class="control-row">
          <label class="search-box admin-filter-control">
            <Search :size="18" />
            <el-input
              v-model="searchQuery"
              :placeholder="t('admin.coursesPage.filters.searchPlaceholder')"
              class="search-input"
              clearable
              @input="handleSearch"
            />
          </label>

          <div class="control-actions">
            <button
              type="button"
              class="ghost-btn"
              :disabled="loading"
              @click="loadCourses"
            >
              <RefreshCw :size="16" />
              <span>{{ t("admin.coursesPage.actions.refresh") }}</span>
            </button>
            <button
              type="button"
              class="ghost-btn"
              @click="showBulkImport = true"
            >
              <Upload :size="16" />
              <span>{{ t("admin.coursesPage.actions.bulkImport") }}</span>
            </button>
          </div>
        </div>

        <div class="results-strip">
          <span class="results-pill">{{ total }}</span>
          <div class="results-meta">
            <span class="results-copy">{{
              t("admin.coursesPage.hero.highlights.scope", {
                value: currentScopeLabel,
              })
            }}</span>
            <span class="results-copy results-copy--muted">{{
              lastLoadedLabel
            }}</span>
          </div>
        </div>

        <div v-if="selectedCourses.length" class="selection-bar">
          <div class="selection-copy">
            <strong>{{
              t("admin.coursesPage.selection.title", {
                count: selectedCourses.length,
              })
            }}</strong>
            <span>{{ t("admin.coursesPage.selection.description") }}</span>
          </div>
          <div class="selection-actions">
            <button
              type="button"
              class="ghost-btn danger-btn"
              :disabled="batchDeleting"
              @click="removeSelectedCourses"
            >
              {{ t("common.delete") }}
            </button>
            <button
              type="button"
              class="ghost-btn"
              :disabled="batchDeleting"
              @click="clearSelection"
            >
              {{ t("admin.coursesPage.actions.clearSelection") }}
            </button>
          </div>
        </div>
      </section>

      <section class="table-card admin-table-shell">
        <TaskStatePanel
          v-if="loadError"
          tone="error"
          icon="alert"
          :title="t('admin.coursesPage.empty.errorTitle')"
          :description="t('admin.coursesPage.empty.errorDescription')"
          :primary-label="t('admin.coursesPage.actions.refresh')"
          @primary="loadCourses"
        />

        <TaskStatePanel
          v-else-if="!loading && !courses.length"
          icon="search"
          :title="
            hasActiveFilters
              ? t('admin.coursesPage.empty.filteredTitle')
              : t('admin.coursesPage.empty.title')
          "
          :description="
            hasActiveFilters
              ? t('admin.coursesPage.empty.filteredDescription')
              : t('admin.coursesPage.empty.description')
          "
          :primary-label="
            hasActiveFilters
              ? t('common.reset')
              : t('admin.coursesPage.actions.refresh')
          "
          @primary="hasActiveFilters ? resetFilters() : loadCourses()"
        />

        <el-table
          v-else
          ref="coursesTable"
          v-loading="loading"
          class="admin-courses-table"
          :data="courses"
          size="small"
          stripe
          row-key="id"
          @selection-change="handleSelectionChange"
        >
          <el-table-column
            type="selection"
            width="52"
            align="center"
            reserve-selection
          />
          <el-table-column
            :label="t('admin.coursesPage.columns.course')"
            min-width="360"
            align="left"
            header-align="center"
            class-name="course-cell-column"
          >
            <template #default="{ row }">
              <div class="entity-cell">
                <div class="entity-avatar">
                  {{ (row.title || "?").charAt(0) }}
                </div>
                <div class="entity-copy">
                  <span class="entity-title">{{ row.title }}</span>
                  <span class="entity-subtitle">{{
                    t("admin.coursesPage.columns.teacherValue", {
                      name: row.teacherName,
                    })
                  }}</span>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            prop="teacherName"
            :label="t('admin.coursesPage.columns.teacher')"
            width="150"
            align="center"
            header-align="center"
          />
          <el-table-column
            prop="enrollCount"
            :label="t('admin.coursesPage.columns.enrollments')"
            width="110"
            align="center"
            header-align="center"
          />
          <el-table-column
            :label="t('admin.coursesPage.columns.status')"
            width="120"
            align="center"
            header-align="center"
          >
            <template #default="{ row }">
              <span class="status-pill" :class="(row.status || '').toLowerCase()">{{
                getStatusLabel(row.status)
              }}</span>
            </template>
          </el-table-column>
          <el-table-column
            :label="t('admin.coursesPage.columns.actions')"
            width="120"
            fixed="right"
            align="center"
            header-align="center"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <button
                  type="button"
                  class="row-action row-action--danger"
                  @click="deleteCourse(row.id)"
                >
                  {{ t("common.delete") }}
                </button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div
          v-if="!loadError && courses.length"
          class="mobile-record-stack"
          :aria-label="t('admin.coursesPage.columns.course')"
        >
          <article v-for="row in courses" :key="row.id" class="mobile-record">
            <div class="mobile-record__head">
              <label class="mobile-record__select">
                <input
                  type="checkbox"
                  :checked="isCourseSelected(row)"
                  :aria-label="row.title"
                  @change="toggleCourseSelection(row)"
                />
              </label>
              <div class="entity-cell mobile-record__identity">
                <div class="entity-avatar">
                  {{ (row.title || "?").charAt(0) }}
                </div>
                <div class="entity-copy">
                  <span class="entity-title">{{ row.title }}</span>
                  <span class="entity-subtitle">{{
                    t("admin.coursesPage.columns.teacherValue", {
                      name: row.teacherName,
                    })
                  }}</span>
                </div>
              </div>
            </div>

            <dl class="mobile-record__meta">
              <div>
                <dt>{{ t("admin.coursesPage.columns.teacher") }}</dt>
                <dd>{{ row.teacherName }}</dd>
              </div>
              <div>
                <dt>{{ t("admin.coursesPage.columns.enrollments") }}</dt>
                <dd>{{ row.enrollCount ?? 0 }}</dd>
              </div>
              <div>
                <dt>{{ t("admin.coursesPage.columns.status") }}</dt>
                <dd>
                  <span
                    class="status-pill"
                    :class="(row.status || '').toLowerCase()"
                  >{{
                    getStatusLabel(row.status)
                  }}</span>
                </dd>
              </div>
            </dl>

            <div class="mobile-record__actions">
              <button
                type="button"
                class="row-action row-action--danger"
                @click="deleteCourse(row.id)"
              >
                {{ t("common.delete") }}
              </button>
            </div>
          </article>
        </div>

        <div v-if="!loadError && total > 10" class="pagination-wrapper">
          <el-pagination
            v-model:current-page="currentPage"
            :total="total"
            background
            layout="total, prev, pager, next"
            @current-change="loadCourses"
          />
        </div>
      </section>

      <BulkImportDialog
        v-model="showBulkImport"
        :title="t('admin.coursesPage.actions.bulkImportTitle')"
        upload-url="/api/admin/courses/bulk-import"
        template-url="/api/admin/templates/courses.xlsx"
        @imported="loadCourses"
      />
    </div>
  </AdminPageShell>
</template>

<script setup>
import { computed, nextTick, onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";
import { ElMessageBox } from "element-plus";
import { RefreshCw, Search, Upload } from "lucide-vue-next";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import TaskStatePanel from "@/components/ui/TaskStatePanel.vue";
import BulkImportDialog from "@/components/admin/BulkImportDialog.vue";
import http from "@/api/http";
import { extractPaginationInfo } from "@/utils/apiHelpers";
import notify from "@/utils/notify";

const { t, locale } = useI18n();
const coursesTable = ref(null);
const loading = ref(false);
const loadError = ref(false);
const batchDeleting = ref(false);
const courses = ref([]);
const selectedCourses = ref([]);
const total = ref(0);
const currentPage = ref(1);
const searchQuery = ref("");

const hasActiveFilters = computed(() => Boolean(searchQuery.value.trim()));
const heroBadge = computed(() => t("admin.coursesPage.hero.badge"));
const currentScopeLabel = computed(
  () => searchQuery.value.trim() || t("admin.coursesPage.hero.highlights.all"),
);
const lastLoadedAt = ref(null);
const showBulkImport = ref(false);
const lastLoadedLabel = computed(() =>
  lastLoadedAt.value
    ? t("admin.coursesPage.results.updatedAt", {
        time: formatTime(lastLoadedAt.value),
      })
    : t("admin.coursesPage.results.updatedUnknown"),
);

const getStatusLabel = (status) =>
  ({
    ACTIVE: t("admin.coursesPage.status.active"),
    DRAFT: t("admin.coursesPage.status.draft"),
    COMPLETED: t("admin.coursesPage.status.completed"),
  })[status] || t("admin.coursesPage.status.active");

const normalizeCourseStatus = (status) => {
  if (status === null || status === undefined) return "ACTIVE";
  if (typeof status === "number") {
    return { 0: "DRAFT", 1: "ACTIVE", 2: "COMPLETED" }[status] || "ACTIVE";
  }

  const normalized = String(status).toUpperCase();
  if (normalized === "0") return "DRAFT";
  if (normalized === "1") return "ACTIVE";
  if (normalized === "2") return "COMPLETED";
  if (normalized === "PUBLISHED") return "ACTIVE";
  if (normalized === "ARCHIVED") return "COMPLETED";
  return normalized;
};

const normalizeCourseRow = (item) => ({
  ...item,
  status: normalizeCourseStatus(item.status),
  teacherName:
    item.teacherName ||
    item.teacherNickname ||
    t("admin.coursesPage.fallbacks.unassigned"),
});

const formatTime = (value) => {
  if (!value) {
    return "--";
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return String(value);
  }
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(date);
};

const clearSelection = () => {
  selectedCourses.value = [];
  coursesTable.value?.clearSelection?.();
};

const handleSelectionChange = (selection) => {
  selectedCourses.value = selection;
};

const isCourseSelected = (course) =>
  selectedCourses.value.some((item) => Number(item.id) === Number(course.id));

const toggleCourseSelection = (course) => {
  selectedCourses.value = isCourseSelected(course)
    ? selectedCourses.value.filter(
        (item) => Number(item.id) !== Number(course.id),
      )
    : [...selectedCourses.value, course];
};

let searchDebounce = null;

const handleSearch = () => {
  clearTimeout(searchDebounce);
  searchDebounce = setTimeout(() => {
    currentPage.value = 1;
    loadCourses();
  }, 260);
};

const resetFilters = () => {
  searchQuery.value = "";
  currentPage.value = 1;
  loadCourses();
};

const deleteCourse = async (id) => {
  const course = courses.value.find((item) => Number(item.id) === Number(id));
  try {
    await ElMessageBox.confirm(
      locale.value === "zh-CN"
        ? `确认删除课程“${course?.title || id}”？此操作不可撤销。`
        : `Delete course "${course?.title || id}"? This action cannot be undone.`,
      t("common.confirm.title"),
      {
        confirmButtonText: t("common.confirm.confirm"),
        cancelButtonText: t("common.confirm.cancel"),
        type: "warning",
        autofocus: false,
      },
    );
  } catch {
    return;
  }
  try {
    await http.delete(`/api/admin/courses/${id}`);
    notify.success(t("admin.coursesPage.messages.deleted"));
    await loadCourses();
  } catch {
    notify.error(t("admin.coursesPage.messages.deleteFailed"));
  }
};

const removeSelectedCourses = async () => {
  if (!selectedCourses.value.length) {
    return;
  }
  try {
    await ElMessageBox.confirm(
      t("admin.coursesPage.messages.batchDeleteConfirm", {
        count: selectedCourses.value.length,
      }),
      t("common.delete"),
      {
        confirmButtonText: t("common.delete"),
        cancelButtonText: t("common.cancel"),
        type: "warning",
        autofocus: false,
      },
    );
  } catch {
    return;
  }

  batchDeleting.value = true;
  const rows = [...selectedCourses.value];
  try {
    const results = await Promise.allSettled(
      rows.map((course) => http.delete(`/api/admin/courses/${course.id}`)),
    );
    const successCount = results.filter(
      (result) => result.status === "fulfilled",
    ).length;
    if (!successCount) {
      notify.error(t("admin.coursesPage.messages.deleteFailed"));
    } else if (successCount < rows.length) {
      notify.warning(
        t("admin.coursesPage.messages.batchPartial", {
          success: successCount,
          total: rows.length,
        }),
      );
    } else {
      notify.success(
        t("admin.coursesPage.messages.batchDeleted", { count: successCount }),
      );
    }
    await loadCourses();
  } finally {
    batchDeleting.value = false;
  }
};

const loadCourses = async () => {
  loading.value = true;
  loadError.value = false;
  try {
    const { data } = await http.get("/api/admin/courses", {
      params: {
        page: currentPage.value,
        keyword: searchQuery.value,
      },
      silentHttpError: true,
    });
    const page = extractPaginationInfo(data.data);
    courses.value = page.records.map(normalizeCourseRow);
    total.value = Math.max(page.total, courses.value.length);
    lastLoadedAt.value = new Date();
    await nextTick();
    clearSelection();
  } catch {
    courses.value = [];
    total.value = 0;
    loadError.value = true;
    clearSelection();
  } finally {
    loading.value = false;
  }
};

onMounted(loadCourses);
</script>

<style scoped>
.admin-courses-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.control-shell,
.table-card {
  background: var(--color-surface);
  border: var(--glass-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-sm);
}

.control-shell {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px 16px;
}

.control-row {
  display: flex;
  gap: 12px;
  align-items: center;
  justify-content: space-between;
}

.results-strip {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 24px;
}

.results-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
}

.results-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 34px;
  min-height: 24px;
  padding: 0 10px;
  border-radius: 999px;
  background: rgba(var(--color-primary-rgb), 0.08);
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 700;
}

.results-copy {
  color: var(--color-text-muted);
  font-size: 12px;
  line-height: 1.4;
}

.results-copy--muted {
  color: var(--color-text-secondary);
}

.search-box {
  display: flex;
  align-items: center;
  gap: 12px;
  flex: 1;
  min-width: 320px;
  max-width: 640px;
  min-height: 44px;
  padding: 0 12px;
  border-radius: var(--radius-base);
  border: var(--glass-border);
  background: var(--surface-2);
}

.search-box:focus-within {
  border-color: var(--color-primary);
  box-shadow: var(--focus-ring);
}

.search-input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: 2px solid transparent;
  background: transparent;
  color: var(--color-text-primary);
  font-size: 14px;
}

.search-box :deep(.el-input__wrapper) {
  width: 100%;
  min-height: 28px;
  padding: 0;
  background: transparent !important;
  border: none !important;
  box-shadow: none !important;
}

.search-box :deep(.el-input__inner) {
  min-width: 240px;
  overflow: visible;
  text-overflow: clip;
}

.control-actions,
.selection-actions,
.row-actions {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}

.row-actions {
  justify-content: center;
  width: 100%;
}

.ghost-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 40px;
  padding: 0 12px;
  border-radius: var(--radius-base);
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  background: var(--surface-1);
  color: var(--color-text);
  font: inherit;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  transition:
    transform var(--transition-fast),
    border-color var(--transition-fast),
    box-shadow var(--transition-fast);
}

.ghost-btn:hover {
  transform: translateY(-1px);
  border-color: rgba(var(--color-primary-rgb), 0.22);
  box-shadow: 0 10px 18px rgba(15, 23, 34, 0.06);
}

.danger-btn {
  color: var(--color-danger);
  border-color: rgba(var(--color-danger-rgb), 0.16);
}

.row-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 40px;
  padding: 0 10px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: 12px;
  background: rgba(var(--color-primary-rgb), 0.07);
  color: var(--color-primary);
  font: inherit;
  font-size: 13px;
  font-weight: 700;
  cursor: pointer;
  transition:
    background var(--transition-fast),
    border-color var(--transition-fast),
    transform var(--transition-fast);
}

.row-action:hover {
  background: rgba(var(--color-primary-rgb), 0.12);
  border-color: rgba(var(--color-primary-rgb), 0.22);
  transform: translateY(-1px);
}

.row-action--danger {
  color: var(--color-danger);
  border-color: rgba(var(--color-danger-rgb), 0.16);
  background: rgba(var(--color-danger-rgb), 0.06);
}

.selection-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  padding: 12px;
  border-radius: var(--radius-base);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  background: var(--surface-2);
}

.selection-copy {
  display: grid;
  gap: 4px;
}

.selection-copy strong {
  color: var(--color-text);
  font-size: 0.98rem;
}

.selection-copy span {
  color: var(--color-text-secondary);
  line-height: 1.5;
}

.table-card {
  padding: 12px;
  overflow-x: auto;
}

.table-card :deep(.el-table) {
  border-radius: var(--radius-md);
}

.admin-courses-table :deep(.el-table__cell) {
  vertical-align: middle;
}

.admin-courses-table :deep(.cell) {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 40px;
}

.admin-courses-table :deep(.el-table__row) {
  height: 48px;
}

.admin-courses-table :deep(.course-cell-column .cell) {
  justify-content: flex-start;
  min-height: 46px;
  padding-left: 16px;
}

.entity-cell {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 12px;
  width: 100%;
  max-width: 560px;
  min-width: 0;
}

.entity-avatar {
  width: 34px;
  height: 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-base);
  background: var(--color-primary);
  color: #fff;
  font-weight: 700;
  flex: 0 0 auto;
}

.entity-copy {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 3px;
  min-width: 0;
  text-align: left;
}

.entity-title {
  color: var(--color-text-primary);
  font-weight: 600;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.entity-subtitle {
  color: var(--color-text-muted);
  font-size: 12px;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  padding: 6px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
}

.status-pill.active {
  background: rgba(95, 122, 99, 0.14);
  color: #2f654d;
}

.status-pill.draft {
  background: rgba(96, 120, 138, 0.14);
  color: #315777;
}

.status-pill.completed {
  background: rgba(182, 83, 74, 0.14);
  color: #9d3b24;
}

.pagination-wrapper {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}

.mobile-record-stack {
  display: none;
  flex-direction: column;
  gap: 12px;
}

.mobile-record {
  display: grid;
  gap: 12px;
  padding: 12px;
  border-radius: var(--radius-base);
  background: var(--surface-2);
  box-shadow: inset 0 0 0 1px rgba(var(--color-primary-rgb), 0.1);
}

.mobile-record__head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  min-width: 0;
}

.mobile-record__select {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  min-width: 44px;
  height: 44px;
}

.mobile-record__select input {
  width: 18px;
  height: 18px;
  accent-color: var(--color-primary);
}

.mobile-record__identity {
  flex: 1;
  max-width: none;
  min-width: 0;
}

.mobile-record .entity-title,
.mobile-record .entity-subtitle {
  overflow: visible;
  text-overflow: clip;
  white-space: normal;
  overflow-wrap: anywhere;
  text-wrap: pretty;
}

.mobile-record .entity-title {
  line-height: 1.35;
}

.mobile-record .entity-subtitle {
  line-height: 1.4;
}

.mobile-record__meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  margin: 0;
}

.mobile-record__meta div {
  min-width: 0;
}

.mobile-record__meta dt {
  color: var(--color-text-muted);
  font-size: 12px;
  line-height: 1.4;
}

.mobile-record__meta dd {
  margin: 2px 0 0;
  color: var(--color-text);
  font-size: 13px;
  font-weight: 700;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.mobile-record__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

@media (max-width: 900px) {
  .control-row,
  .selection-bar {
    flex-direction: column;
    align-items: stretch;
  }

  .results-strip,
  .control-actions,
  .selection-actions {
    justify-content: flex-start;
  }
}

@media (max-width: 768px) {
  .search-box {
    min-width: 0;
    max-width: none;
    width: 100%;
  }

  .control-actions,
  .selection-actions {
    flex-direction: column;
    align-items: stretch;
  }

  .table-card {
    padding: 16px;
    overflow-x: hidden;
  }

  .admin-courses-table {
    display: none;
  }

  .mobile-record-stack {
    display: flex;
  }

  .ghost-btn {
    width: 100%;
    justify-content: center;
  }

  .pagination-wrapper {
    justify-content: center;
  }

  .mobile-record__meta {
    grid-template-columns: 1fr;
  }

  .mobile-record__actions .row-action {
    flex: 1 1 104px;
    min-height: 44px;
  }
}

@media (forced-colors: active) {
  .control-shell,
  .table-card,
  .search-box,
  .ghost-btn,
  .row-action {
    forced-color-adjust: auto;
    border-color: CanvasText !important;
    background: Canvas !important;
    color: CanvasText !important;
  }
}
</style>
