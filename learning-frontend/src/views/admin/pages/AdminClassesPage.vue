<template>
  <AdminPageShell
    compact
    :kicker="t('admin.classesPage.hero.kicker')"
    :title="t('admin.classesPage.hero.title')"
    :description="t('admin.classesPage.hero.description')"
  >
    <section class="summary-grid">
      <article
        v-for="item in summaryCards"
        :key="item.label"
        class="summary-card"
      >
        <span class="summary-label">{{ item.label }}</span>
        <strong class="summary-value">{{ item.value }}</strong>
        <p class="summary-hint">{{ item.hint }}</p>
      </article>
    </section>

    <section class="table-shell">
      <div class="page-actions">
        <label class="search-box">
          <Search :size="18" />
          <el-input
            v-model="searchQuery"
            :placeholder="t('admin.classesPage.filters.searchPlaceholder')"
            class="search-input"
            clearable
            @input="handleSearch"
          />
        </label>
        <button
          type="button"
          class="refresh-btn"
          :disabled="loading"
          @click="loadClasses"
        >
          {{ t("admin.classesPage.actions.refresh") }}
        </button>
      </div>

      <div class="table-card">
        <el-table
          v-loading="loading"
          class="admin-classes-table"
          :data="classes"
          size="small"
          stripe
        >
          <el-table-column
            :label="t('admin.classesPage.columns.classroom')"
            min-width="240"
          >
            <template #default="{ row }">
              <div class="entity-cell">
                <div class="entity-avatar">
                  {{ (row.name || "?").charAt(0) }}
                </div>
                <div class="entity-copy">
                  <span class="entity-title">{{ row.name }}</span>
                  <span class="entity-subtitle">{{
                    t("admin.classesPage.columns.inviteCodeValue", {
                      code: row.inviteCode,
                    })
                  }}</span>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            prop="teacherName"
            :label="t('admin.classesPage.columns.teacher')"
            width="160"
          />
          <el-table-column
            prop="memberCount"
            :label="t('admin.classesPage.columns.members')"
            width="110"
          />
          <el-table-column
            prop="inviteCode"
            :label="t('admin.classesPage.columns.inviteCode')"
            width="140"
          />
          <el-table-column
            :label="t('admin.classesPage.columns.actions')"
            width="140"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <button
                  type="button"
                  class="row-action row-action--danger"
                  @click="deleteClass(row.id)"
                >
                  {{ t("common.delete") }}
                </button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div
          v-if="classes.length"
          class="mobile-record-stack"
          :aria-label="t('admin.classesPage.columns.classroom')"
        >
          <article v-for="row in classes" :key="row.id" class="mobile-record">
            <div class="entity-cell mobile-record__identity">
              <div class="entity-avatar">
                {{ (row.name || "?").charAt(0) }}
              </div>
              <div class="entity-copy">
                <span class="entity-title">{{ row.name }}</span>
                <span class="entity-subtitle">{{
                  t("admin.classesPage.columns.inviteCodeValue", {
                    code: row.inviteCode,
                  })
                }}</span>
              </div>
            </div>

            <dl class="mobile-record__meta">
              <div>
                <dt>{{ t("admin.classesPage.columns.teacher") }}</dt>
                <dd>{{ row.teacherName }}</dd>
              </div>
              <div>
                <dt>{{ t("admin.classesPage.columns.members") }}</dt>
                <dd>{{ row.memberCount }}</dd>
              </div>
              <div>
                <dt>{{ t("admin.classesPage.columns.inviteCode") }}</dt>
                <dd>{{ row.inviteCode }}</dd>
              </div>
            </dl>

            <div class="mobile-record__actions">
              <button
                type="button"
                class="row-action row-action--danger"
                @click="deleteClass(row.id)"
              >
                {{ t("common.delete") }}
              </button>
            </div>
          </article>
        </div>

        <div class="pagination-wrapper">
          <el-pagination
            v-model:current-page="currentPage"
            :total="total"
            background
            layout="prev, pager, next"
            @current-change="loadClasses"
          />
        </div>
      </div>
    </section>
  </AdminPageShell>
</template>

<script setup>
import { computed, onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";
import { Search } from "lucide-vue-next";
import http from "../../../api/http";
import { extractPaginationInfo } from "../../../utils/apiHelpers";
import notify from "../../../utils/notify";
import AdminPageShell from "../../../components/admin/AdminPageShell.vue";

const { t } = useI18n();
const loading = ref(false);
const classes = ref([]);
const total = ref(0);
const currentPage = ref(1);
const searchQuery = ref("");

const normalizeClassRow = (item) => ({
  ...item,
  teacherName:
    item.teacherName ||
    item.teacherNickname ||
    (item.teacherId
      ? `#${item.teacherId}`
      : t("admin.classesPage.fallbacks.unassigned")),
  memberCount: item.memberCount ?? item.studentCount ?? item.totalMembers ?? 0,
  inviteCode:
    item.inviteCode || item.code || t("admin.classesPage.fallbacks.emptyCode"),
});

const summaryCards = computed(() => {
  const classCount = classes.value.length;
  const memberTotal = classes.value.reduce(
    (sum, item) => sum + (item.memberCount || 0),
    0,
  );
  const averageMembers = classCount ? Math.round(memberTotal / classCount) : 0;
  return [
    {
      label: t("admin.classesPage.summary.total.label"),
      value: total.value,
      hint: t("admin.classesPage.summary.total.hint"),
    },
    {
      label: t("admin.classesPage.summary.current.label"),
      value: classCount,
      hint: t(
        searchQuery.value
          ? "admin.classesPage.summary.current.filteredHint"
          : "admin.classesPage.summary.current.defaultHint",
      ),
    },
    {
      label: t("admin.classesPage.summary.members.label"),
      value: memberTotal,
      hint: t("admin.classesPage.summary.members.hint"),
    },
    {
      label: t("admin.classesPage.summary.average.label"),
      value: averageMembers,
      hint: t("admin.classesPage.summary.average.hint"),
    },
  ];
});

let searchDebounce = null;

const handleSearch = () => {
  clearTimeout(searchDebounce);
  searchDebounce = setTimeout(() => loadClasses(), 260);
};

const deleteClass = async (id) => {
  try {
    await http.delete(`/api/admin/classes/${id}`);
    notify.success(t("admin.classesPage.messages.deleted"));
    loadClasses();
  } catch {
    notify.error(t("admin.classesPage.messages.deleteFailed"));
  }
};

const loadClasses = async () => {
  loading.value = true;
  try {
    const { data } = await http.get("/api/admin/classes", {
      params: {
        page: currentPage.value,
        keyword: searchQuery.value,
      },
      silentHttpError: true,
    });
    const page = extractPaginationInfo(data?.data);
    classes.value = page.records.map(normalizeClassRow);
    total.value = Math.max(Number(page.total) || 0, classes.value.length);
  } catch (error) {
    console.error("[AdminClasses] load failed", error);
    console.warn("[AdminClasses] table fallback rendered", error);
  } finally {
    loading.value = false;
  }
};

onMounted(loadClasses);
</script>

<style scoped>
.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.summary-card {
  min-height: 82px;
  padding: 12px 16px;
  border-radius: var(--radius-base);
  border: var(--glass-border);
  background: var(--color-surface);
  box-shadow: var(--shadow-sm);
}

.summary-label {
  display: block;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.16em;
  text-transform: uppercase;
  color: rgba(78, 103, 134, 0.72);
}

.summary-value {
  display: block;
  margin-top: 6px;
  font-family: var(--font-heading);
  font-size: 1.35rem;
  color: var(--color-text);
}

.summary-hint {
  margin: 6px 0 0;
  color: var(--color-text-secondary);
  font-size: 13px;
}

.table-shell {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.page-actions {
  display: flex;
  gap: 16px;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
}

.search-box {
  display: flex;
  align-items: center;
  gap: 12px;
  flex: 1 1 320px;
  min-width: 0;
  max-width: 460px;
  padding: 0 12px;
  min-height: 44px;
  border-radius: var(--radius-base);
  border: var(--glass-border);
  background: var(--color-surface);
}

.search-box :deep(.el-input__wrapper),
.search-box :deep(.el-input__wrapper.is-focus) {
  border: none !important;
  box-shadow: none !important;
  background: transparent !important;
  padding-left: 0;
  padding-right: 0;
}

.search-input {
  flex: 1;
  border: none;
  outline: 2px solid transparent;
  background: transparent;
  color: var(--color-text-primary);
  font-size: 14px;
}

.refresh-btn {
  border: none;
  border-radius: var(--radius-base);
  min-height: 44px;
  padding: 0 16px;
  background: var(--color-primary);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  box-shadow: 0 8px 16px rgba(var(--color-primary-rgb), 0.18);
}

.refresh-btn:disabled {
  opacity: 0.6;
  cursor: wait;
}

.table-card {
  padding: 12px;
  border-radius: var(--radius-card);
  border: var(--glass-border);
  background: var(--color-surface);
  box-shadow: var(--shadow-sm);
}

.table-card :deep(.el-table) {
  border-radius: var(--radius-sm);
  overflow: hidden;
}

.admin-classes-table :deep(.el-table__row) {
  height: 48px;
}

.admin-classes-table :deep(.cell) {
  min-height: 40px;
}

.entity-cell {
  display: flex;
  align-items: center;
  gap: 12px;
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
}

.entity-copy {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.entity-title {
  color: var(--color-text-primary);
  font-weight: 600;
}

.entity-subtitle {
  color: var(--color-text-muted);
  font-size: 12px;
}

.row-actions {
  display: flex;
  justify-content: flex-end;
}

.row-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  padding: 0 14px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: 12px;
  background: rgba(var(--color-primary-rgb), 0.07);
  color: var(--color-primary);
  font: inherit;
  font-size: 13px;
  font-weight: 700;
  cursor: pointer;
  white-space: normal;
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

.pagination-wrapper {
  display: flex;
  justify-content: flex-end;
  margin-top: 18px;
}

.mobile-record-stack {
  display: none;
  flex-direction: column;
  gap: 10px;
}

.mobile-record {
  display: grid;
  gap: 12px;
  padding: 12px;
  border-radius: var(--radius-base);
  background: var(--surface-2);
  box-shadow: inset 0 0 0 1px rgba(var(--color-primary-rgb), 0.1);
}

.mobile-record__identity {
  min-width: 0;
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

[data-theme="dark"] .summary-card,
[data-theme="dark"] .table-card,
[data-theme="dark"] .search-box {
  background: rgba(35, 43, 51, 0.94);
  border-color: rgba(110, 143, 186, 0.14);
}

[data-theme="dark"] .summary-label,
[data-theme="dark"] .summary-hint,
[data-theme="dark"] .entity-subtitle {
  color: rgba(186, 201, 222, 0.72);
}

@media (max-width: 1024px) {
  .summary-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 768px) {
  .summary-grid {
    grid-template-columns: 1fr;
  }

  .page-actions {
    flex-direction: column;
    align-items: stretch;
  }

  .search-box {
    max-width: none;
  }

  .table-card {
    padding: 14px;
    overflow-x: hidden;
  }

  .admin-classes-table {
    display: none;
  }

  .mobile-record-stack {
    display: flex;
  }

  .row-action {
    min-width: 44px;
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
</style>
