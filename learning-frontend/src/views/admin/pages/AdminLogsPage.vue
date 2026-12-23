<template>
  <AdminPageShell
    compact
    :kicker="t('admin.logs.hero.kicker')"
    :title="t('admin.logs.hero.title')"
    :description="t('admin.logs.hero.description')"
    :badge="t('admin.logs.hero.badge')"
  >
    <section class="filters-card admin-control-shell">
      <div class="filters-copy">
        <span class="filters-kicker">{{ t("admin.logs.filters.kicker") }}</span>
        <h2>{{ t("admin.logs.filters.title") }}</h2>
        <p>{{ t("admin.logs.filters.description") }}</p>
      </div>
      <div class="page-actions">
        <label class="filter-field">
          <span class="filter-label">{{
            t("admin.logs.filters.typeLabel")
          }}</span>
          <el-select
            v-model="typeFilter"
            class="admin-filter-control"
            :placeholder="t('admin.logs.filters.typePlaceholder')"
            clearable
            @change="handleFilterChange"
          >
            <el-option
              v-for="type in typeOptions"
              :key="type"
              :label="getActivityTypeLabel(type)"
              :value="type"
            />
          </el-select>
        </label>
        <div
          class="filter-field filter-field--wide filter-field--desktop-range"
        >
          <span class="filter-label">{{
            t("admin.logs.filters.rangeLabel")
          }}</span>
          <el-date-picker
            v-model="dateRange"
            class="admin-log-date-range admin-filter-control"
            type="daterange"
            range-separator="至"
            :start-placeholder="t('admin.logs.filters.startPlaceholder')"
            :end-placeholder="t('admin.logs.filters.endPlaceholder')"
            @change="handleFilterChange"
          />
        </div>

        <div
          class="filter-field filter-field--wide mobile-date-range"
          role="group"
          :aria-label="t('admin.logs.filters.rangeLabel')"
        >
          <span class="filter-label">{{
            t("admin.logs.filters.rangeLabel")
          }}</span>
          <label class="mobile-date-field">
            <span class="mobile-date-label">{{
              t("admin.logs.filters.startPlaceholder")
            }}</span>
            <el-date-picker
              v-model="startDate"
              class="admin-log-date-single admin-filter-control"
              type="date"
              :placeholder="t('admin.logs.filters.startPlaceholder')"
              @change="handleFilterChange"
            />
          </label>
          <label class="mobile-date-field">
            <span class="mobile-date-label">{{
              t("admin.logs.filters.endPlaceholder")
            }}</span>
            <el-date-picker
              v-model="endDate"
              class="admin-log-date-single admin-filter-control"
              type="date"
              :placeholder="t('admin.logs.filters.endPlaceholder')"
              @change="handleFilterChange"
            />
          </label>
        </div>
      </div>
    </section>

    <section class="table-card admin-table-shell">
      <div class="table-header">
        <div>
          <span class="table-eyebrow">{{ t("admin.logs.table.kicker") }}</span>
          <h3>{{ t("admin.logs.table.title") }}</h3>
        </div>
        <p>{{ t("admin.logs.table.subtitle", { count: total }) }}</p>
      </div>
      <div v-if="loadError" class="logs-load-error" role="alert">
        <span>{{ loadError }}</span>
        <button type="button" class="retry-btn" @click="loadLogs">
          {{ t("common.retry") }}
        </button>
      </div>

      <el-table
        v-loading="loading"
        class="admin-logs-table"
        :data="logs"
        size="small"
        stripe
        :empty-text="t('admin.logs.states.empty')"
      >
        <el-table-column :label="t('admin.logs.columns.type')" width="170">
          <template #default="{ row }">
            <el-tag :type="getActivityTagType(row.activityType)" size="small">
              {{ getActivityTypeLabel(row.activityType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column :label="t('admin.logs.columns.title')" min-width="180">
          <template #default="{ row }">{{ getActivityHeadline(row) }}</template>
        </el-table-column>
        <el-table-column
          :label="t('admin.logs.columns.summary')"
          min-width="240"
          show-overflow-tooltip
        >
          <template #default="{ row }">{{
            getActivitySummary(row) || "-"
          }}</template>
        </el-table-column>
        <el-table-column :label="t('admin.logs.columns.scope')" min-width="200">
          <template #default="{ row }">
            <span class="scope-text">{{ formatScope(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="t('admin.logs.columns.actor')" width="150">
          <template #default="{ row }">
            <span class="user-name">{{
              row.userName || t("admin.logs.fallbacks.system")
            }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="t('admin.logs.columns.time')" width="180">
          <template #default="{ row }">{{
            formatDate(row.occurredAt)
          }}</template>
        </el-table-column>
      </el-table>

      <div
        v-if="!loading && logs.length"
        class="mobile-log-list"
        role="list"
        :aria-label="t('admin.logs.table.title')"
      >
        <article
          v-for="row in logs"
          :key="row.id || `${row.activityType}-${row.occurredAt}`"
          class="mobile-log-card"
          role="listitem"
        >
          <div class="mobile-log-head">
            <el-tag
              class="mobile-log-type"
              :type="getActivityTagType(row.activityType)"
              size="small"
            >
              {{ getActivityTypeLabel(row.activityType) }}
            </el-tag>
            <div class="mobile-log-copy">
              <h3 class="mobile-log-title">{{ getActivityHeadline(row) }}</h3>
              <p class="mobile-log-summary">
                {{ getActivitySummary(row) || "-" }}
              </p>
            </div>
          </div>

          <dl class="mobile-log-meta">
            <div class="mobile-log-field mobile-log-scope">
              <dt>{{ t("admin.logs.columns.scope") }}</dt>
              <dd>{{ formatScope(row) }}</dd>
            </div>
            <div class="mobile-log-field mobile-log-actor">
              <dt>{{ t("admin.logs.columns.actor") }}</dt>
              <dd>{{ row.userName || t("admin.logs.fallbacks.system") }}</dd>
            </div>
            <div class="mobile-log-field mobile-log-time">
              <dt>{{ t("admin.logs.columns.time") }}</dt>
              <dd>{{ formatDate(row.occurredAt) }}</dd>
            </div>
          </dl>
        </article>
      </div>

      <div v-if="!loading && logs.length === 0" class="mobile-log-empty">
        {{ t("admin.logs.states.empty") }}
      </div>

      <div class="pagination-wrapper">
        <el-pagination
          v-model:current-page="currentPage"
          :page-size="pageSize"
          :total="total"
          background
          layout="total, prev, pager, next"
          @current-change="loadLogs"
        />
      </div>
    </section>
  </AdminPageShell>
</template>

<script setup>
import { computed, onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";
import http from "../../../api/http";
import dayjs from "dayjs";
import AdminPageShell from "../../../components/admin/AdminPageShell.vue";
import {
  KNOWN_ADMIN_ACTIVITY_TYPES,
  buildAdminActivityRangeParams,
  getAdminActivityHeadline,
  getAdminActivitySummary,
  getAdminActivityTagType,
  getAdminActivityTypeLabel,
  normalizeAdminActivityPage,
} from "../../../utils/adminActivity";

const { t } = useI18n();
const loading = ref(false);
const logs = ref([]);
const total = ref(0);
const currentPage = ref(1);
const pageSize = ref(10);
const typeFilter = ref("");
const dateRange = ref([]);
const typeOptions = ref([...KNOWN_ADMIN_ACTIVITY_TYPES]);

const startDate = computed({
  get: () => dateRange.value?.[0] || "",
  set: (value) => {
    dateRange.value = [value || "", dateRange.value?.[1] || ""];
  },
});

const endDate = computed({
  get: () => dateRange.value?.[1] || "",
  set: (value) => {
    dateRange.value = [dateRange.value?.[0] || "", value || ""];
  },
});

const formatDate = (d) => (d ? dayjs(d).format("YYYY-MM-DD HH:mm:ss") : "");
const formatScope = (row) =>
  [row.className, row.courseTitle].filter(Boolean).join(" / ") ||
  t("admin.logs.fallbacks.global");
const getActivityTypeLabel = (type) => getAdminActivityTypeLabel(type);
const getActivityTagType = (type) => getAdminActivityTagType(type);
const getActivityHeadline = (row) => getAdminActivityHeadline(row);
const getActivitySummary = (row) => getAdminActivitySummary(row);

const mergeTypeOptions = (records = []) => {
  const merged = new Set(typeOptions.value);
  records.forEach((item) => {
    if (item.activityType) {
      merged.add(item.activityType);
    }
  });
  typeOptions.value = Array.from(merged);
};

const handleFilterChange = () => {
  currentPage.value = 1;
  loadLogs();
};

const loadError = ref("");

const loadLogs = async () => {
  loading.value = true;
  loadError.value = "";
  try {
    const params = {
      page: currentPage.value,
      size: pageSize.value,
      ...buildAdminActivityRangeParams(dateRange.value),
    };
    if (typeFilter.value) {
      params.type = typeFilter.value;
    }
    const { data } = await http.get("/api/admin/logs", {
      params,
      silentHttpError: true,
    });
    const page = normalizeAdminActivityPage(data.data);
    logs.value = page.records;
    total.value = page.total;
    mergeTypeOptions(page.records);
  } catch (e) {
    console.warn("[AdminLogs] logs load failed", e);
    logs.value = [];
    total.value = 0;
    loadError.value =
      e?.response?.data?.msg || "日志数据加载失败，请检查网络后重试";
  } finally {
    loading.value = false;
  }
};

onMounted(loadLogs);
</script>

<style scoped>
.logs-load-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  margin-bottom: 12px;
  border-radius: 10px;
  background: rgba(var(--color-danger-rgb), 0.1);
  border: 1px solid #fecaca;
  color: #b91c1c;
  font-size: 13px;
}

.logs-load-error .retry-btn {
  padding: 6px 12px;
  border-radius: 8px;
  border: 1px solid #fca5a5;
  background: var(--surface-1);
  color: #b91c1c;
  font-weight: 600;
  cursor: pointer;
}

.filters-card {
  display: grid;
  grid-template-columns: minmax(200px, 260px) minmax(0, 1fr);
  gap: 12px;
  padding: 12px 16px;
  border-radius: var(--radius-lg);
  background: var(--surface-2);
  border: var(--glass-border);
  box-shadow: var(--shadow-sm);
  min-width: 0;
}

.filters-copy h2,
.table-header h3 {
  margin: 4px 0 6px;
  font-family: var(--font-heading);
  color: var(--color-text);
  font-size: 18px;
  line-height: 1.2;
  letter-spacing: 0;
}

.filters-copy p,
.table-header p {
  margin: 0;
  color: var(--color-text-secondary);
  line-height: 1.38;
  font-size: 12px;
}

.filters-copy {
  min-width: 0;
}

.filters-kicker,
.table-eyebrow {
  display: inline-flex;
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.18em;
  text-transform: uppercase;
  color: rgba(78, 103, 134, 0.72);
}

.page-actions {
  display: grid;
  grid-template-columns: minmax(180px, 0.8fr) minmax(280px, 1.2fr);
  gap: 8px;
  align-items: stretch;
  min-width: 0;
}

.filter-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
  width: 100%;
}

.filter-field--wide {
  min-width: 0;
  width: 100%;
  overflow-x: auto;
  scrollbar-gutter: stable both-edges;
}

.mobile-date-range {
  display: none;
}

.filter-label {
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: rgba(78, 103, 134, 0.72);
}

.filter-field :deep(.el-select__wrapper),
.filter-field :deep(.el-date-editor.el-input__wrapper),
.filter-field :deep(.el-date-editor--daterange) {
  width: 100%;
  min-width: 0;
  min-height: 44px;
  border-radius: var(--radius-base);
  background: var(--surface-2);
  box-shadow: 0 0 0 1px rgba(var(--color-primary-rgb), 0.1) inset;
}

.filter-field :deep(.el-select),
.filter-field :deep(.el-date-editor) {
  width: 100%;
  min-width: 0;
}

.filter-field--wide :deep(.el-date-editor),
.filter-field--wide :deep(.el-date-editor--daterange),
.filter-field--wide :deep(.el-input__wrapper) {
  width: 100%;
  min-width: min(100%, 320px);
  box-sizing: border-box;
}

.filter-field :deep(.el-date-editor .el-range-input) {
  min-width: 8ch;
  border: 0;
  box-shadow: none;
  outline: 2px solid transparent;
  appearance: none;
  -webkit-appearance: none;
  background: transparent;
  color: var(--color-text);
  font-size: 13px;
  line-height: 1.35;
  white-space: nowrap;
}

.filter-field :deep(.el-date-editor input),
.filter-field :deep(.el-date-editor--daterange input) {
  border: 0 !important;
  box-shadow: none !important;
  outline: 2px solid transparent !important;
  appearance: none !important;
  -webkit-appearance: none !important;
  background: transparent !important;
}

.filter-field :deep(.el-date-editor .el-range-separator),
.filter-field :deep(.el-date-editor .el-range__icon),
.filter-field :deep(.el-date-editor .el-range__close-icon) {
  flex: 0 0 auto;
  color: var(--color-text-muted);
}

.user-name {
  font-weight: 500;
  color: var(--color-text-primary);
}

.scope-text {
  color: var(--color-text-secondary, #606266);
}

.table-card {
  background: var(--surface-1);
  border-radius: var(--radius-card);
  padding: 12px;
  border: var(--glass-border);
  box-shadow: var(--shadow-sm);
  overflow-x: auto;
  scrollbar-gutter: stable both-edges;
}

.table-card :deep(.el-table) {
  border-radius: var(--radius-sm);
  overflow: hidden;
}

.admin-logs-table {
  min-width: 980px;
  width: 100%;
}

.mobile-log-list,
.mobile-log-empty {
  display: none;
}

.table-header {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: flex-end;
  margin-bottom: 10px;
}

.admin-logs-table :deep(.el-table__header-wrapper th) {
  font-size: 13px;
  font-weight: 700;
}

.admin-logs-table :deep(.el-table__row) {
  height: 48px;
}

.admin-logs-table :deep(.cell) {
  min-height: 40px;
  line-height: 1.35;
  white-space: normal;
  overflow-wrap: anywhere;
}

.admin-logs-table :deep(.el-table__cell) {
  padding: 6px 0;
}

.mobile-log-card {
  display: grid;
  gap: 12px;
  min-width: 0;
  padding: 12px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  border-radius: var(--radius-base);
  background: var(--surface-2);
}

.mobile-log-head {
  display: grid;
  gap: 10px;
  min-width: 0;
}

.mobile-log-type {
  width: fit-content;
  max-width: 100%;
  min-height: 32px;
  white-space: normal;
  overflow-wrap: anywhere;
}

.mobile-log-copy,
.mobile-log-meta,
.mobile-log-field {
  min-width: 0;
}

.mobile-log-title {
  margin: 0;
  font-family: var(--font-heading);
  font-size: 0.98rem;
  font-weight: 700;
  line-height: 1.35;
  color: var(--color-text);
  overflow-wrap: anywhere;
  text-wrap: pretty;
}

.mobile-log-summary {
  margin: 6px 0 0;
  color: var(--color-text-secondary);
  font-size: 0.85rem;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.mobile-log-meta {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin: 0;
}

.mobile-log-field {
  display: grid;
  gap: 5px;
  align-content: start;
  padding: 8px;
  border-radius: var(--radius-sm);
  background: var(--surface-1);
}

.mobile-log-field dt,
.mobile-log-field dd {
  min-width: 0;
  margin: 0;
  overflow-wrap: anywhere;
}

.mobile-log-field dt {
  color: var(--color-text-muted);
  font-size: 0.75rem;
  font-weight: 700;
}

.mobile-log-field dd {
  color: var(--color-text);
  font-size: 0.85rem;
  line-height: 1.4;
}

.mobile-log-empty {
  padding: 14px;
  border: 1px dashed rgba(var(--color-primary-rgb), 0.16);
  border-radius: var(--radius-base);
  color: var(--color-text-secondary);
  background: var(--surface-2);
}

.pagination-wrapper {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}

[data-theme="dark"] .filters-card,
[data-theme="dark"] .table-card {
  background: rgba(28, 34, 41, 0.96);
  border-color: rgba(110, 143, 186, 0.14);
}

/* Mobile Responsive */
@media (max-width: 768px) {
  .filters-card,
  .page-actions {
    grid-template-columns: 1fr;
  }

  .filter-field,
  .filter-field--wide {
    width: 100%;
  }

  .filter-field--wide {
    grid-column: 1 / -1;
  }

  .filter-field--desktop-range {
    display: none;
  }

  .mobile-date-range {
    display: grid;
    gap: 10px;
    overflow-x: visible;
    scrollbar-gutter: auto;
  }

  .mobile-date-field {
    display: grid;
    gap: 6px;
    min-width: 0;
  }

  .mobile-date-label {
    color: var(--color-text-secondary);
    font-size: 0.82rem;
    font-weight: 700;
    line-height: 1.35;
    overflow-wrap: anywhere;
  }

  .mobile-date-field :deep(.el-date-editor),
  .mobile-date-field :deep(.el-input__wrapper) {
    width: 100%;
    max-width: 100%;
    min-width: 0;
    min-height: 44px;
    box-sizing: border-box;
  }

  .table-header {
    flex-direction: column;
    align-items: flex-start;
  }

  .table-card {
    padding: 14px;
    border-radius: var(--radius-md);
    overflow-x: visible;
  }

  .admin-logs-table {
    display: none;
  }

  .mobile-log-list {
    display: grid;
    gap: 10px;
  }

  .mobile-log-empty {
    display: block;
  }

  .pagination-wrapper {
    justify-content: center;
  }
}

@media (max-width: 560px) {
  .mobile-log-meta {
    grid-template-columns: 1fr;
  }
}
</style>

<style>
.admin-log-date-range.el-date-editor,
.admin-log-date-range.el-date-editor--daterange {
  width: 100%;
  background: var(--surface-1) !important;
  background-color: var(--surface-1) !important;
  color: var(--text-primary);
}

.admin-log-date-range .el-range-input,
.admin-log-date-range input {
  border: 0 !important;
  box-shadow: none !important;
  outline: 2px solid transparent !important;
  appearance: none !important;
  -webkit-appearance: none !important;
  background: transparent !important;
}

.admin-log-date-range .el-range-input:focus,
.admin-log-date-range input:focus {
  border: 0 !important;
  box-shadow: none !important;
  outline: 2px solid transparent !important;
}
</style>
