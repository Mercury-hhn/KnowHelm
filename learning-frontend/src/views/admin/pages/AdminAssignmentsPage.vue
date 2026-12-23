<template>
  <AdminPageShell
    compact
    :kicker="t('admin.assignmentsPage.hero.kicker')"
    :title="t('admin.assignmentsPage.hero.title')"
    :description="t('admin.assignmentsPage.hero.description')"
  >
    <template #actions>
      <button type="button" class="hero-action" @click="openCreateDialog">
        <Plus :size="18" />
        <span>{{ t("admin.assignmentsPage.hero.create") }}</span>
      </button>
    </template>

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

    <section class="workspace-card">
      <div class="toolbar">
        <label class="search-box">
          <Search :size="18" />
          <el-input
            v-model="searchQuery"
            class="search-input"
            :placeholder="t('admin.assignmentsPage.filters.searchPlaceholder')"
            clearable
          />
        </label>

        <el-select
          v-model="courseFilter"
          class="toolbar-select"
          clearable
          :placeholder="t('admin.assignmentsPage.filters.coursePlaceholder')"
        >
          <el-option
            v-for="course in courseOptions"
            :key="course.id"
            :label="course.title"
            :value="course.id"
          />
        </el-select>

        <div class="tab-group">
          <button
            type="button"
            :class="['tab-btn', { active: activeTab === 'all' }]"
            @click="activeTab = 'all'"
          >
            {{ t("admin.assignmentsPage.tabs.all") }}
          </button>
          <button
            type="button"
            :class="['tab-btn', { active: activeTab === 'pending' }]"
            @click="activeTab = 'pending'"
          >
            {{ t("admin.assignmentsPage.tabs.pending") }}
            <span v-if="pendingCount" class="pending-badge">{{
              pendingCount
            }}</span>
          </button>
        </div>
      </div>

      <div class="table-card">
        <el-table
          v-loading="loading"
          class="admin-assignments-table"
          :data="filteredAssignments"
          size="small"
          stripe
        >
          <el-table-column
            :label="t('admin.assignmentsPage.columns.assignment')"
            min-width="280"
          >
            <template #default="{ row }">
              <div class="entity-cell">
                <div class="entity-avatar">
                  {{ (row.title || "?").charAt(0) }}
                </div>
                <div class="entity-copy">
                  <span class="entity-title">{{ row.title }}</span>
                  <span class="entity-subtitle">
                    {{
                      row.courseTitle ||
                      row.courseName ||
                      t("admin.assignmentsPage.fallbacks.course")
                    }}
                    <span v-if="row.className"> · {{ row.className }}</span>
                  </span>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column
            :label="t('admin.assignmentsPage.columns.deadline')"
            width="160"
          >
            <template #default="{ row }">
              {{ formatDate(row.deadline) }}
            </template>
          </el-table-column>
          <el-table-column
            :label="t('admin.assignmentsPage.columns.submissions')"
            width="100"
          >
            <template #default="{ row }">{{
              row.submissionCount || 0
            }}</template>
          </el-table-column>
          <el-table-column
            :label="t('admin.assignmentsPage.columns.graded')"
            width="100"
          >
            <template #default="{ row }">{{ row.gradedCount || 0 }}</template>
          </el-table-column>
          <el-table-column
            :label="t('admin.assignmentsPage.columns.pending')"
            width="100"
          >
            <template #default="{ row }">{{ row.ungradedCount || 0 }}</template>
          </el-table-column>
          <el-table-column
            :label="t('admin.assignmentsPage.columns.actions')"
            width="196"
            fixed="right"
          >
            <template #default="{ row }">
              <div class="row-actions">
                <button
                  type="button"
                  class="row-action"
                  @click="openEditDialog(row)"
                >
                  {{ t("common.edit") }}
                </button>
                <router-link
                  :to="`/admin/assignments/${row.id}`"
                  class="row-action row-action--link"
                  >{{ t("admin.assignmentsPage.actions.detail") }}</router-link
                >
                <button
                  type="button"
                  class="row-action row-action--danger"
                  :disabled="saving"
                  @click="deleteAssignment(row)"
                >
                  {{ t("common.delete") }}
                </button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div
          v-if="filteredAssignments.length"
          class="mobile-record-stack"
          :aria-label="t('admin.assignmentsPage.columns.assignment')"
        >
          <article
            v-for="row in filteredAssignments"
            :key="row.id"
            class="mobile-record"
          >
            <div class="entity-cell mobile-record__identity">
              <div class="entity-avatar">
                {{ (row.title || "?").charAt(0) }}
              </div>
              <div class="entity-copy">
                <span class="entity-title">{{ row.title }}</span>
                <span class="entity-subtitle">
                  {{
                    row.courseTitle ||
                    row.courseName ||
                    t("admin.assignmentsPage.fallbacks.course")
                  }}
                  <span v-if="row.className"> · {{ row.className }}</span>
                </span>
              </div>
            </div>

            <dl class="mobile-record__meta">
              <div>
                <dt>{{ t("admin.assignmentsPage.columns.deadline") }}</dt>
                <dd>{{ formatDate(row.deadline) }}</dd>
              </div>
              <div>
                <dt>{{ t("admin.assignmentsPage.columns.submissions") }}</dt>
                <dd>{{ row.submissionCount || 0 }}</dd>
              </div>
              <div>
                <dt>{{ t("admin.assignmentsPage.columns.graded") }}</dt>
                <dd>{{ row.gradedCount || 0 }}</dd>
              </div>
              <div>
                <dt>{{ t("admin.assignmentsPage.columns.pending") }}</dt>
                <dd>{{ row.ungradedCount || 0 }}</dd>
              </div>
            </dl>

            <div class="mobile-record__actions">
              <button
                type="button"
                class="row-action"
                @click="openEditDialog(row)"
              >
                {{ t("common.edit") }}
              </button>
              <router-link
                :to="`/admin/assignments/${row.id}`"
                class="row-action row-action--link"
                >{{ t("admin.assignmentsPage.actions.detail") }}</router-link
              >
              <button
                type="button"
                class="row-action row-action--danger"
                :disabled="saving"
                @click="deleteAssignment(row)"
              >
                {{ t("common.delete") }}
              </button>
            </div>
          </article>
        </div>

        <div
          v-if="!loading && filteredAssignments.length === 0"
          class="empty-state"
        >
          <NotebookPen :size="20" />
          <h3>{{ t("admin.assignmentsPage.empty.title") }}</h3>
          <p>{{ t("admin.assignmentsPage.empty.description") }}</p>
        </div>
      </div>
    </section>

    <el-dialog
      v-model="dialogVisible"
      :title="
        editingAssignment
          ? t('admin.assignmentsPage.dialog.editTitle')
          : t('admin.assignmentsPage.dialog.createTitle')
      "
      width="560px"
    >
      <el-form label-position="top">
        <el-form-item
          :label="t('admin.assignmentsPage.dialog.fields.title')"
          required
        >
          <el-input
            v-model="assignmentForm.title"
            :placeholder="t('admin.assignmentsPage.dialog.placeholders.title')"
          />
        </el-form-item>
        <el-form-item
          :label="t('admin.assignmentsPage.dialog.fields.description')"
        >
          <el-input
            v-model="assignmentForm.description"
            type="textarea"
            :rows="4"
            :placeholder="
              t('admin.assignmentsPage.dialog.placeholders.description')
            "
          />
        </el-form-item>
        <div class="dialog-grid">
          <el-form-item
            :label="t('admin.assignmentsPage.dialog.fields.course')"
            required
          >
            <el-select
              v-model="assignmentForm.courseId"
              filterable
              class="dialog-control"
              :placeholder="
                t('admin.assignmentsPage.dialog.placeholders.course')
              "
            >
              <el-option
                v-for="course in courseOptions"
                :key="course.id"
                :label="course.title"
                :value="course.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item
            :label="t('admin.assignmentsPage.dialog.fields.classroom')"
          >
            <el-select
              v-model="assignmentForm.classId"
              clearable
              filterable
              class="dialog-control"
              :placeholder="
                t('admin.assignmentsPage.dialog.placeholders.classroom')
              "
            >
              <el-option
                v-for="item in classOptions"
                :key="item.id"
                :label="item.name"
                :value="item.id"
              />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item
          :label="t('admin.assignmentsPage.dialog.fields.deadline')"
        >
          <el-date-picker
            v-model="assignmentForm.deadline"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            :placeholder="
              t('admin.assignmentsPage.dialog.placeholders.deadline')
            "
            class="dialog-control"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{
          t("common.cancel")
        }}</el-button>
        <el-button type="primary" :loading="saving" @click="saveAssignment">{{
          t("common.save")
        }}</el-button>
      </template>
    </el-dialog>
  </AdminPageShell>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from "vue";
import { useI18n } from "vue-i18n";
import dayjs from "dayjs";
import { NotebookPen, Plus, Search } from "lucide-vue-next";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import http from "@/api/http";
import notify, { confirmAction } from "@/utils/notify";

const { t } = useI18n();

const loading = ref(true);
const saving = ref(false);
const activeTab = ref("all");
const searchQuery = ref("");
const courseFilter = ref(null);
const assignments = ref([]);
const courseOptions = ref([]);
const classOptions = ref([]);
const dialogVisible = ref(false);
const editingAssignment = ref(null);

const assignmentForm = reactive({
  title: "",
  description: "",
  courseId: null,
  classId: null,
  deadline: "",
});

const pendingCount = computed(
  () =>
    assignments.value.filter(
      (item) =>
        Number(item.submissionCount || 0) > Number(item.gradedCount || 0),
    ).length,
);

const filteredAssignments = computed(() => {
  const keyword = searchQuery.value.trim().toLowerCase();
  return assignments.value.filter((item) => {
    const pendingOnly =
      activeTab.value === "pending"
        ? Number(item.submissionCount || 0) > Number(item.gradedCount || 0)
        : true;
    const matchesCourse = courseFilter.value
      ? Number(item.courseId) === Number(courseFilter.value)
      : true;
    const haystack = [
      item.title,
      item.courseTitle,
      item.courseName,
      item.className,
    ]
      .filter(Boolean)
      .join(" ")
      .toLowerCase();
    const matchesKeyword = !keyword || haystack.includes(keyword);
    return pendingOnly && matchesCourse && matchesKeyword;
  });
});

const summaryCards = computed(() => {
  const total = assignments.value.length;
  const graded = assignments.value.filter(
    (item) =>
      Number(item.submissionCount || 0) > 0 &&
      Number(item.ungradedCount || 0) === 0,
  ).length;
  const completion = total ? `${Math.round((graded / total) * 100)}%` : "0%";
  return [
    {
      label: t("admin.assignmentsPage.summary.total.label"),
      value: total,
      hint: t("admin.assignmentsPage.summary.total.hint"),
    },
    {
      label: t("admin.assignmentsPage.summary.pending.label"),
      value: pendingCount.value,
      hint: t("admin.assignmentsPage.summary.pending.hint"),
    },
    {
      label: t("admin.assignmentsPage.summary.closed.label"),
      value: graded,
      hint: t("admin.assignmentsPage.summary.closed.hint"),
    },
    {
      label: t("admin.assignmentsPage.summary.rate.label"),
      value: completion,
      hint: t("admin.assignmentsPage.summary.rate.hint"),
    },
  ];
});

const formatDate = (value) =>
  value ? dayjs(value).format("YYYY-MM-DD HH:mm") : "-";

const normalizeAssignment = (item) => ({
  ...item,
  submissionCount: Number(item.submissionCount || 0),
  gradedCount: Number(item.gradedCount || 0),
  ungradedCount: Number(
    item.ungradedCount ||
      Math.max(
        0,
        Number(item.submissionCount || 0) - Number(item.gradedCount || 0),
      ),
  ),
});

const resetForm = () => {
  editingAssignment.value = null;
  Object.assign(assignmentForm, {
    title: "",
    description: "",
    courseId: null,
    classId: null,
    deadline: "",
  });
};

const loadAssignments = async () => {
  loading.value = true;
  try {
    const { data } = await http.get("/api/assignments/teaching", {
      silentHttpError: true,
    });
    assignments.value = Array.isArray(data?.data)
      ? data.data.map(normalizeAssignment)
      : [];
  } catch (error) {
    assignments.value = [];
    console.warn("[AdminAssignments] list load failed", error);
  } finally {
    loading.value = false;
  }
};

const normalizePagedList = (payload) => {
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload?.records)) return payload.records;
  return [];
};

const loadOptions = async () => {
  try {
    const [coursesRes, classesRes] = await Promise.all([
      http.get("/api/courses", {
        params: { page: 1, size: 100 },
        silentHttpError: true,
      }),
      http.get("/api/classes/teaching", { silentHttpError: true }),
    ]);
    courseOptions.value = normalizePagedList(coursesRes.data?.data);
    classOptions.value = normalizePagedList(classesRes.data?.data);
  } catch (error) {
    courseOptions.value = [];
    classOptions.value = [];
    console.warn("[AdminAssignments] options load failed", error);
  }
};

const openCreateDialog = () => {
  resetForm();
  dialogVisible.value = true;
};

const openEditDialog = (assignment) => {
  editingAssignment.value = assignment;
  Object.assign(assignmentForm, {
    title: assignment.title || "",
    description: assignment.description || "",
    courseId: assignment.courseId || null,
    classId: assignment.classId || null,
    deadline: assignment.deadline
      ? dayjs(assignment.deadline).format("YYYY-MM-DDTHH:mm:ss")
      : "",
  });
  dialogVisible.value = true;
};

const saveAssignment = async () => {
  if (!assignmentForm.title?.trim() || !assignmentForm.courseId) {
    notify.warning(t("admin.assignmentsPage.messages.formIncomplete"));
    return;
  }
  saving.value = true;
  try {
    const payload = {
      title: assignmentForm.title.trim(),
      description: assignmentForm.description?.trim() || "",
      courseId: Number(assignmentForm.courseId),
      classId: assignmentForm.classId ? Number(assignmentForm.classId) : null,
      deadline: assignmentForm.deadline || null,
    };
    if (editingAssignment.value?.id) {
      await http.put(`/api/assignments/${editingAssignment.value.id}`, payload);
      notify.success(t("admin.assignmentsPage.messages.updated"));
    } else {
      await http.post("/api/assignments", payload);
      notify.success(t("admin.assignmentsPage.messages.created"));
    }
    dialogVisible.value = false;
    resetForm();
    await loadAssignments();
  } catch (error) {
    notify.error(
      error.response?.data?.msg ||
        t("admin.assignmentsPage.messages.saveFailed"),
    );
  } finally {
    saving.value = false;
  }
};

const deleteAssignment = async (assignment) => {
  const confirmed = await confirmAction(
    t("admin.assignmentsPage.messages.deleteConfirm", {
      title: assignment?.title || "",
    }),
  );
  if (!confirmed || !assignment?.id) {
    return;
  }
  saving.value = true;
  try {
    await http.delete(`/api/assignments/${assignment.id}`);
    notify.success(t("admin.assignmentsPage.messages.deleted"));
    await loadAssignments();
  } catch (error) {
    notify.error(
      error.response?.data?.msg ||
        t("admin.assignmentsPage.messages.deleteFailed"),
    );
  } finally {
    saving.value = false;
  }
};

onMounted(async () => {
  await Promise.all([loadAssignments(), loadOptions()]);
});
</script>

<style scoped>
.hero-action {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 36px;
  padding: 0 12px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  border-radius: var(--radius-base);
  background: var(--gradient-primary);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  box-shadow: var(--shadow-xs);
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.summary-card,
.workspace-card,
.table-card {
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  background: var(--surface-1);
  box-shadow: var(--shadow-sm);
}

.summary-card {
  min-height: 82px;
  border-radius: var(--radius-base);
  padding: 12px 16px;
}

.summary-label {
  display: block;
  font-size: 12px;
  color: var(--color-text-muted);
}

.summary-value {
  display: block;
  margin-top: 6px;
  font-size: 1.35rem;
  color: var(--color-text);
}

.summary-hint {
  margin: 6px 0 0;
  color: var(--color-text-secondary);
  font-size: 13px;
  line-height: 1.45;
}

.workspace-card {
  border-radius: var(--radius-card);
  padding: 16px;
}

.toolbar {
  display: grid;
  grid-template-columns: minmax(240px, 1.8fr) 220px auto;
  gap: 8px;
  align-items: center;
  margin-bottom: 12px;
}

.search-box {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  min-height: 44px;
  padding: 0 12px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: var(--radius-base);
  background: var(--surface-1);
}

.search-box:focus-within {
  border-color: var(--color-primary);
  box-shadow: var(--focus-ring);
}

.search-box :deep(.el-input__wrapper) {
  background: transparent !important;
  border: none !important;
  box-shadow: none !important;
  padding-inline: 0;
}

.search-input {
  width: 100%;
  border: none;
  outline: 2px solid transparent;
  background: transparent;
  color: var(--color-text);
}

.toolbar-select {
  width: 100%;
  min-width: 0;
}

.toolbar-select :deep(.el-select__wrapper) {
  min-height: 44px;
}

.toolbar-select :deep(.el-select__placeholder),
.toolbar-select :deep(.el-select__selected-item) {
  white-space: normal;
  overflow-wrap: anywhere;
  line-height: 1.25;
}

.tab-group {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px;
  border-radius: var(--radius-card);
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  background: var(--surface-2);
}

.tab-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-height: 36px;
  padding: 0 12px;
  border: none;
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--color-text-secondary);
  font-weight: 600;
  cursor: pointer;
  white-space: normal;
  text-align: center;
}

.tab-btn.active {
  background: var(--gradient-primary);
  color: #fff;
}

.pending-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 22px;
  height: 22px;
  padding: 0 6px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.2);
}

.table-card {
  border-radius: var(--radius-md);
  padding: 12px;
}

.table-card :deep(.el-table) {
  border-radius: var(--radius-sm);
}

.admin-assignments-table :deep(.el-table__row) {
  height: 48px;
}

.admin-assignments-table :deep(.cell) {
  min-height: 40px;
  display: flex;
  align-items: center;
}

.entity-cell {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.entity-avatar {
  width: 34px;
  height: 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-base);
  background: rgba(var(--color-primary-rgb), 0.12);
  color: var(--color-primary-dark);
  font-weight: 700;
  flex: 0 0 auto;
}

.entity-copy {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.entity-title {
  font-weight: 700;
  color: var(--color-text);
  line-height: 1.35;
  overflow-wrap: anywhere;
  text-wrap: pretty;
}

.entity-subtitle {
  color: var(--color-text-muted);
  font-size: 13px;
  line-height: 1.35;
  overflow-wrap: anywhere;
}

.row-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}

.row-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 32px;
  padding: 0 12px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: var(--radius-base);
  background: rgba(var(--color-primary-rgb), 0.07);
  color: var(--color-primary);
  font: inherit;
  font-size: 13px;
  font-weight: 700;
  text-decoration: none;
  cursor: pointer;
  white-space: normal;
  text-align: center;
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

.row-action:disabled {
  cursor: not-allowed;
  opacity: 0.55;
  transform: none;
}

.row-action--danger {
  color: var(--color-danger);
  border-color: rgba(var(--color-danger-rgb), 0.16);
  background: rgba(var(--color-danger-rgb), 0.06);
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

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  padding: 14px 6px 6px;
  color: var(--color-text-secondary);
}

.empty-state h3,
.empty-state p {
  margin: 0;
}

.dialog-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.dialog-control {
  width: 100%;
}

@media (max-width: 1100px) {
  .summary-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .toolbar {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .summary-grid,
  .dialog-grid {
    grid-template-columns: 1fr;
  }

  .toolbar {
    align-items: stretch;
    grid-template-columns: 1fr;
    grid-auto-flow: row;
    grid-auto-columns: auto;
    overflow: visible;
    scroll-snap-type: none;
  }

  .search-box,
  .toolbar-select,
  .tab-group {
    width: 100%;
  }

  .tab-group {
    display: grid;
    grid-template-columns: 1fr;
  }

  .tab-btn {
    min-height: 44px;
  }

  .table-card {
    overflow-x: hidden;
  }

  .admin-assignments-table {
    display: none;
  }

  .mobile-record-stack {
    display: flex;
  }

  .mobile-record__meta {
    grid-template-columns: 1fr;
  }

  .mobile-record__identity {
    align-items: flex-start;
  }

  .mobile-record__actions .row-action {
    flex: 1 1 104px;
    min-height: 44px;
  }
}
</style>
