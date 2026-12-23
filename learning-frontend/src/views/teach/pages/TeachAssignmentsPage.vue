<template>
  <div class="teach-assignments-page">
    <section class="page-header">
      <div class="header-content">
        <div class="header-copy">
          <p class="page-kicker">
            {{
              adminMode
                ? t("teach.assignmentBoard.hero.adminKicker")
                : t("teach.assignmentBoard.hero.teacherKicker")
            }}
          </p>
          <h1 class="page-title">
            {{
              adminMode
                ? t("teach.assignmentBoard.hero.adminTitle")
                : t("teach.assignmentBoard.hero.teacherTitle")
            }}
          </h1>
          <p class="page-subtitle">
            {{
              adminMode
                ? t("teach.assignmentBoard.hero.adminSubtitle")
                : t("teach.assignmentBoard.hero.teacherSubtitle")
            }}
          </p>
        </div>
        <div class="header-side">
          <button
            type="button"
            class="header-btn"
            @click="openAssignmentDialog()"
          >
            <Plus :size="18" />
            {{ t("teach.assignmentBoard.actions.create") }}
          </button>
          <div
            class="summary-strip"
            :aria-label="t('teach.assignmentBoard.aria.summary')"
          >
            <article
              v-for="card in assignmentSummaryCards"
              :key="card.key"
              class="summary-pill"
            >
              <span>{{ card.label }}</span>
              <strong>{{ card.value }}</strong>
            </article>
          </div>
        </div>
      </div>
    </section>

    <div v-if="writeUncertain" role="alert" class="state-panel">
      <p>{{ t("teach.courseManager.messages.writeUnknown") }}</p>
      <button type="button" class="header-btn" @click="loadAssignments">
        {{ t("common.retry") }}
      </button>
      <button type="button" class="header-btn" @click="discardUncertainDraft">
        {{ t("common.cancel") }}
      </button>
    </div>

    <div class="tabs-container">
      <div
        class="tabs-nav"
        role="group"
        :aria-label="t('teach.assignmentBoard.aria.filters')"
      >
        <button
          :class="['tab', { active: activeTab === 'all' }]"
          type="button"
          :aria-pressed="activeTab === 'all'"
          @click="activeTab = 'all'"
        >
          {{ t("teach.assignmentBoard.tabs.all") }}
        </button>
        <button
          :class="['tab', { active: activeTab === 'pending' }]"
          type="button"
          :aria-pressed="activeTab === 'pending'"
          @click="activeTab = 'pending'"
        >
          {{ t("teach.assignmentBoard.tabs.pending") }}
          <span v-if="pendingCount" class="badge">{{ pendingCount }}</span>
        </button>
      </div>
    </div>

    <div class="content-container">
      <div v-if="loading" class="loading-list">
        <div v-for="i in 5" :key="i" class="skeleton-item"></div>
      </div>

      <div v-else-if="filteredAssignments.length" class="assignments-list">
        <article
          v-for="item in filteredAssignments"
          :key="item.id"
          class="assignment-card"
        >
          <div class="assignment-info">
            <h3 class="assignment-title">{{ item.title }}</h3>
            <p class="assignment-meta">
              <span>{{
                item.courseTitle ||
                item.courseName ||
                t("teach.assignmentBoard.fallbacks.course")
              }}</span>
              <span v-if="item.className">· {{ item.className }}</span>
              <span v-if="item.deadline"
                >·
                {{
                  t("teach.assignmentBoard.card.deadline", {
                    time: formatDate(item.deadline),
                  })
                }}</span
              >
            </p>
          </div>
          <div class="assignment-stats">
            <div class="stat-item">
              <span class="stat-value">{{ item.submissionCount ?? "—" }}</span>
              <span class="stat-label">{{
                t("teach.assignmentBoard.stats.submitted")
              }}</span>
            </div>
            <div class="stat-item">
              <span class="stat-value">{{ item.gradedCount ?? "—" }}</span>
              <span class="stat-label">{{
                t("teach.assignmentBoard.stats.graded")
              }}</span>
            </div>
            <div class="stat-item">
              <span class="stat-value">{{ item.ungradedCount ?? "—" }}</span>
              <span class="stat-label">{{
                t("teach.assignmentBoard.stats.pending")
              }}</span>
            </div>
          </div>
          <div class="card-actions">
            <button
              type="button"
              class="secondary-btn"
              @click="openAssignmentDialog(item)"
            >
              {{ t("common.edit") }}
            </button>
            <router-link
              :to="`${routeBase}/assignments/${item.id}`"
              class="action-btn"
            >
              {{
                adminMode
                  ? t("teach.assignmentBoard.actions.detail")
                  : t("teach.assignmentBoard.actions.review")
              }}
            </router-link>
            <button
              type="button"
              class="danger-btn"
              :disabled="saving"
              @click="deleteAssignment(item)"
            >
              {{ t("common.delete") }}
            </button>
          </div>
        </article>
      </div>

      <TaskStatePanel
        v-else-if="loadError"
        tone="error"
        icon="alert"
        :title="t('teach.assignmentBoard.messages.loadFailed')"
        :description="t('teach.assignmentBoard.messages.recoveryDescription')"
        :primary-label="t('common.retry')"
        :secondary-label="t('teach.assignmentBoard.actions.create')"
        @primary="loadAssignments"
        @secondary="openAssignmentDialog()"
      />

      <TaskStatePanel
        v-else
        icon="list"
        :title="
          adminMode
            ? t('teach.assignmentBoard.empty.adminTitle')
            : t('teach.assignmentBoard.empty.teacherTitle')
        "
        :description="
          adminMode
            ? t('teach.assignmentBoard.empty.adminDescription')
            : t('teach.assignmentBoard.empty.teacherDescription')
        "
        :primary-label="t('teach.assignmentBoard.actions.create')"
        @primary="openAssignmentDialog()"
      />
    </div>

    <el-dialog
      v-model="dialogVisible"
      :title="
        editingAssignment
          ? t('teach.assignmentBoard.dialog.editTitle')
          : t('teach.assignmentBoard.dialog.createTitle')
      "
      width="min(560px, 92vw)"
      class="assignment-editor-dialog"
      append-to-body
      :before-close="beforeCloseAssignment"
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
    >
      <div v-if="optionsError" role="alert" class="state-panel">
        <p>{{ t("teach.assessmentWorkflow.loadFailed") }}</p>
        <button type="button" class="header-btn" @click="loadAdminOptions">
          {{ t("common.retry") }}
        </button>
      </div>
      <el-form
        label-position="top"
        :disabled="saving || writeUncertain || optionsLoading || optionsError"
      >
        <el-form-item
          :label="t('teach.assignmentBoard.dialog.fields.title')"
          required
        >
          <el-input
            v-model="assignmentForm.title"
            :placeholder="t('teach.assignmentBoard.dialog.placeholders.title')"
          />
        </el-form-item>
        <el-form-item
          :label="t('teach.assignmentBoard.dialog.fields.description')"
        >
          <el-input
            v-model="assignmentForm.description"
            type="textarea"
            :rows="4"
            :placeholder="
              t('teach.assignmentBoard.dialog.placeholders.description')
            "
          />
        </el-form-item>
        <div class="dialog-grid">
          <el-form-item
            :label="t('teach.assignmentBoard.dialog.fields.course')"
            required
          >
            <el-select
              v-model="assignmentForm.courseId"
              fit-input-width
              popper-class="assignment-scope-popper"
              :placeholder="
                t('teach.assignmentBoard.dialog.placeholders.course')
              "
              filterable
              class="dialog-control"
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
            :label="t('teach.assignmentBoard.dialog.fields.classroom')"
          >
            <el-select
              v-model="assignmentForm.classId"
              fit-input-width
              popper-class="assignment-scope-popper"
              :placeholder="
                t('teach.assignmentBoard.dialog.placeholders.classroom')
              "
              clearable
              filterable
              class="dialog-control"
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
          :label="t('teach.assignmentBoard.dialog.fields.deadline')"
        >
          <el-date-picker
            v-model="assignmentForm.deadline"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            :disabled-date="disablePastDate"
            :placeholder="
              t('teach.assignmentBoard.dialog.placeholders.deadline')
            "
            class="dialog-control"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="closeAssignmentDialog">{{
          t("common.cancel")
        }}</el-button>
        <el-button
          type="primary"
          :loading="saving"
          :disabled="writeUncertain || optionsLoading || optionsError"
          @click="saveAssignment"
          >{{ t("common.save") }}</el-button
        >
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import {
  computed,
  onMounted,
  onBeforeUnmount,
  reactive,
  ref,
  watch,
} from "vue";
import { useI18n } from "vue-i18n";
import { useRoute, onBeforeRouteLeave } from "vue-router";
import dayjs from "dayjs";
import TaskStatePanel from "@/components/ui/TaskStatePanel.vue";
import http from "../../../api/http";
import notify, { confirmAction } from "../../../utils/notify";
import { Plus } from "lucide-vue-next";
import { useAuthStore } from "@/store/auth";

const { t } = useI18n();
const auth = useAuthStore();
const route = useRoute();

const adminMode = computed(() => route.path.startsWith("/admin"));
const routeBase = computed(() => (adminMode.value ? "/admin" : "/teach"));

const loading = ref(true);
const loadError = ref(false);
const saving = ref(false);
const writeUncertain = ref(false);
let pageEpoch = 0;
let disposed = false;
let assignmentsRequestId = 0;
let optionsRequestId = 0;
const currentOperation = () => {
  const epoch = pageEpoch;
  return () => !disposed && epoch === pageEpoch;
};
const activeTab = ref("all");
const assignments = ref([]);
const courseOptions = ref([]);
const classOptions = ref([]);
const optionsLoading = ref(false);
const optionsError = ref(false);
const dialogVisible = ref(false);
const formBaseline = ref("");
const editingAssignment = ref(null);
const assignmentForm = reactive({
  title: "",
  description: "",
  courseId: null,
  classId: null,
  deadline: "",
});

const formatDate = (value) => (value ? dayjs(value).format("MM/DD HH:mm") : "");

const pendingCount = computed(
  () =>
    assignments.value.filter(
      (item) =>
        Number(item.submissionCount ?? "—") > Number(item.gradedCount ?? "—"),
    ).length,
);

const filteredAssignments = computed(() => {
  if (activeTab.value === "pending") {
    return assignments.value.filter(
      (item) =>
        Number(item.submissionCount ?? "—") > Number(item.gradedCount ?? "—"),
    );
  }
  return assignments.value;
});

const assignmentSummaryCards = computed(() => [
  {
    key: "assignments",
    label: t("teach.assignmentBoard.tabs.all"),
    value: loading.value || loadError.value ? "—" : assignments.value.length,
  },
  {
    key: "submitted",
    label: t("teach.assignmentBoard.stats.submitted"),
    value:
      loading.value || loadError.value ? "—" : summaryCount("submissionCount"),
  },
  {
    key: "pending",
    label: t("teach.assignmentBoard.stats.pending"),
    value:
      loading.value || loadError.value ? "—" : summaryCount("ungradedCount"),
  },
]);

const resetAssignmentForm = () => {
  editingAssignment.value = null;
  Object.assign(assignmentForm, {
    title: "",
    description: "",
    courseId: null,
    classId: null,
    deadline: "",
  });
};

const countValue = (value) =>
  value !== null &&
  value !== undefined &&
  value !== "" &&
  Number.isSafeInteger(Number(value)) &&
  Number(value) >= 0
    ? Number(value)
    : null;
const normalizeAssignment = (item) => {
  const submissionCount = countValue(item.submissionCount);
  const gradedCount = countValue(item.gradedCount);
  return {
    ...item,
    submissionCount,
    gradedCount,
    ungradedCount:
      countValue(item.ungradedCount) ??
      (submissionCount !== null && gradedCount !== null
        ? Math.max(0, submissionCount - gradedCount)
        : null),
  };
};
const summaryCount = (field) =>
  assignments.value.some((item) => item[field] === null)
    ? "—"
    : assignments.value.reduce((total, item) => total + item[field], 0);

const notifyLocalizedError = (messageKey) => {
  notify.error(t(messageKey));
};

const loadAssignments = async () => {
  if (disposed || !auth.isAuthenticated) return;
  const current = currentOperation();
  const requestId = ++assignmentsRequestId;
  const isCurrent = () => current() && requestId === assignmentsRequestId;
  loading.value = true;
  loadError.value = false;
  try {
    const { data } = await http.get("/api/assignments/teaching", {
      silentHttpError: true,
    });
    if (!isCurrent()) return;
    assignments.value = Array.isArray(data?.data)
      ? data.data.map(normalizeAssignment)
      : [];
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[TeachAssignmentsPage] load assignments failed", error);
    assignments.value = [];
    loadError.value = true;
  } finally {
    if (isCurrent()) loading.value = false;
  }
};

const loadAdminOptions = async () => {
  if (disposed || !auth.isAuthenticated) return;
  const current = currentOperation();
  const requestId = ++optionsRequestId;
  const isCurrent = () => current() && requestId === optionsRequestId;
  optionsLoading.value = true;
  optionsError.value = false;
  try {
    const [coursesRes, classesRes] = await Promise.all([
      http.get("/api/courses/teaching", { silentHttpError: true }),
      http.get("/api/classes/teaching", { silentHttpError: true }),
    ]);
    if (!isCurrent()) return;
    courseOptions.value = Array.isArray(coursesRes.data?.data)
      ? coursesRes.data.data
      : [];
    classOptions.value = Array.isArray(classesRes.data?.data)
      ? classesRes.data.data
      : [];
  } catch (error) {
    if (!isCurrent()) return;
    optionsError.value = true;
    console.error("[TeachAssignmentsPage] load admin options failed", error);
    courseOptions.value = [];
    classOptions.value = [];
    console.warn("[TeachAssignmentsPage] options fallback rendered", error);
  } finally {
    if (isCurrent()) optionsLoading.value = false;
  }
};

const openAssignmentDialog = (assignment = null) => {
  if (saving.value || writeUncertain.value || !auth.isAuthenticated) return;
  if (assignment) {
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
  } else {
    resetAssignmentForm();
  }
  dialogVisible.value = true;
  formBaseline.value = JSON.stringify(assignmentForm);
};

const mayDiscard = async () => {
  if (saving.value) return false;
  if (
    !dialogVisible.value ||
    JSON.stringify(assignmentForm) === formBaseline.value
  )
    return true;
  const isCurrent = currentOperation();
  return (
    (await confirmAction(t("teach.resourcePreparation.discardDraft"))) &&
    isCurrent()
  );
};
const closeAssignmentDialog = async () => {
  if (await mayDiscard()) dialogVisible.value = false;
};
const beforeCloseAssignment = async (done) => {
  if (await mayDiscard()) done();
};
const discardUncertainDraft = async () => {
  const isCurrent = currentOperation();
  if (
    saving.value ||
    !(await confirmAction(t("teach.resourcePreparation.discardDraft"))) ||
    !isCurrent()
  )
    return;
  writeUncertain.value = false;
  dialogVisible.value = false;
  resetAssignmentForm();
};
onBeforeRouteLeave(mayDiscard);
const beforeUnload = (event) => {
  if (
    dialogVisible.value &&
    JSON.stringify(assignmentForm) !== formBaseline.value
  ) {
    event.preventDefault();
    event.returnValue = "";
  }
};
window.addEventListener("beforeunload", beforeUnload);

const disablePastDate = (date) => {
  const todayStart = new Date();
  todayStart.setHours(0, 0, 0, 0);
  return date.getTime() < todayStart.getTime();
};

const saveAssignment = async () => {
  if (
    saving.value ||
    writeUncertain.value ||
    optionsLoading.value ||
    optionsError.value ||
    !auth.isAuthenticated
  )
    return;
  const isCurrent = currentOperation();
  if (!assignmentForm.title?.trim() || !assignmentForm.courseId) {
    notify.warning(t("teach.assignmentBoard.messages.formIncomplete"));
    return;
  }
  if (!editingAssignment.value?.id && assignmentForm.deadline) {
    const deadlineMs = new Date(assignmentForm.deadline).getTime();
    if (Number.isFinite(deadlineMs) && deadlineMs <= Date.now()) {
      notify.warning("作业截止时间必须晚于当前时间");
      return;
    }
  }
  saving.value = true;
  let acknowledged = false;
  try {
    const payload = {
      title: assignmentForm.title.trim(),
      description: assignmentForm.description?.trim() || "",
      courseId: Number(assignmentForm.courseId),
      classId: assignmentForm.classId ? Number(assignmentForm.classId) : null,
      deadline: assignmentForm.deadline || null,
    };
    const editingId = editingAssignment.value?.id;
    const reply = editingId
      ? await http.put(`/api/assignments/${editingId}`, payload)
      : await http.post("/api/assignments", payload);
    acknowledged = true;
    if (!isCurrent()) return;
    const targetId = Number(editingId || reply?.data?.data?.id);
    if (!Number.isSafeInteger(targetId) || targetId <= 0)
      throw new Error("Unconfirmed assignment identity");
    await loadAssignments();
    if (!isCurrent()) return;
    const saved = assignments.value.find(
      (item) => Number(item.id) === targetId,
    );
    const sameDate = (value) =>
      value ? dayjs(value).format("YYYY-MM-DDTHH:mm:ss") : null;
    if (
      loadError.value ||
      !saved ||
      saved.title !== payload.title ||
      (saved.description || "") !== payload.description ||
      Number(saved.courseId) !== payload.courseId ||
      (saved.classId == null ? null : Number(saved.classId)) !==
        payload.classId ||
      sameDate(saved.deadline) !== sameDate(payload.deadline)
    )
      throw new Error("Assignment readback did not confirm the write");
    notify.success(
      t(
        editingId
          ? "teach.assignmentBoard.messages.updated"
          : "teach.assignmentBoard.messages.created",
      ),
    );
    dialogVisible.value = false;
    resetAssignmentForm();
    await loadAssignments();
  } catch (error) {
    if (!isCurrent()) return;
    if (
      acknowledged ||
      !error?.response ||
      Number(error.response.status) >= 500 ||
      Number(error.response.data?.code) >= 500
    ) {
      writeUncertain.value = true;
      notify.warning(t("teach.courseManager.messages.writeUnknown"));
      await loadAssignments();
      return;
    }
    console.error("[TeachAssignmentsPage] save assignment failed", error);
    notifyLocalizedError("teach.assignmentBoard.messages.saveFailed");
  } finally {
    if (isCurrent()) saving.value = false;
  }
};

const deleteAssignment = async (assignment) => {
  if (saving.value || writeUncertain.value || !auth.isAuthenticated) return;
  const isCurrent = currentOperation();
  const confirmed = await confirmAction(
    t("teach.assignmentBoard.messages.deleteConfirm", {
      title: assignment?.title || "",
    }),
  );
  if (!confirmed || !assignment?.id || !isCurrent() || saving.value) {
    return;
  }
  saving.value = true;
  try {
    await http.delete(`/api/assignments/${assignment.id}`);
    if (!isCurrent()) return;
    notify.success(t("teach.assignmentBoard.messages.deleted"));
    await loadAssignments();
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[TeachAssignmentsPage] delete assignment failed", error);
    notifyLocalizedError("teach.assignmentBoard.messages.deleteFailed");
  } finally {
    if (isCurrent()) saving.value = false;
  }
};

defineExpose({
  openAssignmentDialog,
});

onMounted(async () => {
  await Promise.all([loadAssignments(), loadAdminOptions()]);
});
watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.profile?.role,
    () => auth.isAuthenticated,
    routeBase,
  ],
  () => {
    pageEpoch++;
    assignmentsRequestId++;
    optionsRequestId++;
    assignments.value = [];
    courseOptions.value = [];
    classOptions.value = [];
    optionsLoading.value = false;
    optionsError.value = false;
    activeTab.value = "all";
    dialogVisible.value = false;
    saving.value = false;
    writeUncertain.value = false;
    loading.value = false;
    loadError.value = false;
    resetAssignmentForm();
    void Promise.all([loadAssignments(), loadAdminOptions()]);
  },
  { flush: "sync" },
);
onBeforeUnmount(() => {
  disposed = true;
  pageEpoch++;
  window.removeEventListener("beforeunload", beforeUnload);
});
</script>

<style scoped>
.teach-assignments-page {
  min-height: 100dvh;
  padding: 20px 24px 36px;
  background: var(--color-bg-base, #f5f7fa);
  font-size: 1rem;
  overflow-wrap: anywhere;
}

.page-header {
  background: var(--surface-1);
  max-width: 1000px;
  margin: 0 auto;
  padding: 16px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
}

.header-content {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.header-copy {
  min-width: 0;
}

.header-side {
  min-width: 0;
  display: flex;
  flex-direction: row;
  align-items: flex-end;
  gap: 12px;
}

.page-kicker {
  margin: 0 0 6px;
  color: var(--color-text-muted);
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0;
  text-transform: none;
}

.page-title {
  font-size: 1.375rem;
  font-weight: 700;
  color: var(--color-text);
  margin: 0 0 4px;
}

.page-subtitle {
  font-size: 0.875rem;
  color: var(--color-text-secondary);
  margin: 0;
}

.header-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 38px;
  padding: 0 12px;
  background: var(--gradient-primary);
  border: 1px solid transparent;
  border-radius: var(--radius-base);
  color: #fff;
  font-size: 0.875rem;
  cursor: pointer;
  box-shadow: var(--shadow-xs);
  transition:
    transform 0.2s ease,
    box-shadow 0.2s ease,
    background 0.2s ease;
}

.header-btn:hover {
  transform: translateY(-1px);
  box-shadow: var(--shadow-sm);
}

.summary-strip {
  display: grid;
  grid-template-columns: repeat(3, minmax(86px, 1fr));
  gap: 8px;
}

.summary-pill {
  min-width: 86px;
  padding: 8px 12px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: var(--radius-base);
  background: rgba(var(--color-primary-rgb), 0.06);
  color: var(--color-text-secondary);
  box-shadow: none;
}

.summary-pill span,
.summary-pill strong {
  display: block;
}

.summary-pill span {
  margin-bottom: 4px;
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0;
}

.summary-pill strong {
  font-size: 1.125rem;
  line-height: 1;
  color: var(--color-text);
}

.tabs-container {
  max-width: 1000px;
  margin: 10px auto 0;
  padding: 0;
  position: relative;
  z-index: 2;
}

.tabs-nav {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  background: var(--surface-2);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  padding: 4px;
}

.tab {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  min-width: 92px;
  min-height: 36px;
  padding: 0 16px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  font-size: 0.875rem;
  font-weight: 600;
  color: var(--text-secondary);
  cursor: pointer;
  transition:
    background-color var(--transition-fast),
    color var(--transition-fast),
    box-shadow var(--transition-fast);
}

.tab:hover {
  background: var(--surface-1);
  color: var(--text-primary);
}

.tab:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}

.tab.active {
  background: var(--surface-1);
  color: var(--color-primary);
  box-shadow: var(--shadow-1);
}

.badge {
  min-width: 22px;
  padding: 4px 8px;
  background: rgba(205, 77, 52, 0.94);
  color: #fff;
  border-radius: 999px;
  font-size: 0.75rem;
  font-weight: 700;
  line-height: 1;
}

.content-container {
  max-width: 1000px;
  margin: 0 auto;
  padding: 12px 0 0;
}

.loading-list,
.assignments-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.skeleton-item {
  height: 112px;
  background: linear-gradient(90deg, #f0f0f0 25%, #e8e8e8 50%, #f0f0f0 75%);
  background-size: 200% 100%;
  animation: skeleton 1.5s infinite;
  border-radius: var(--radius-base);
}

@keyframes skeleton {
  0% {
    background-position: 200% 0;
  }

  100% {
    background-position: -200% 0;
  }
}

.assignment-card {
  display: flex;
  align-items: center;
  gap: 16px;
  min-height: 82px;
  padding: 12px 16px;
  background: var(--color-bg-surface, #fff);
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
}

.assignment-info {
  flex: 1;
  min-width: 0;
}

.assignment-title {
  font-size: 1rem;
  font-weight: 600;
  color: var(--color-text-primary, #1a1a1a);
  margin: 0 0 6px;
}

.assignment-meta {
  font-size: 0.8125rem;
  color: var(--color-text-muted, #909399);
  margin: 0;
}

.assignment-stats {
  display: flex;
  gap: 12px;
}

.stat-item {
  text-align: center;
}

.stat-value {
  display: block;
  font-size: 1.25rem;
  font-weight: 700;
  color: var(--color-primary, #2d4f79);
}

.stat-label {
  font-size: 0.75rem;
  color: var(--color-text-muted, #909399);
}

.card-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
}

.action-btn,
.secondary-btn,
.danger-btn {
  min-height: 36px;
  border-radius: var(--radius-base);
  padding: 0 12px;
  font-size: 0.875rem;
  font-weight: 600;
  text-decoration: none;
  cursor: pointer;
  transition:
    transform 0.2s ease,
    box-shadow 0.2s ease,
    border-color 0.2s ease,
    background 0.2s ease;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-shadow: none;
}

.action-btn {
  border: 1px solid var(--color-primary);
  background: var(--color-primary);
  color: var(--text-inverse);
}

.action-btn:hover {
  background: var(--color-primary-hover);
}

.secondary-btn {
  border: 1px solid var(--border-default);
  background: var(--surface-2);
  color: var(--text-primary);
}

.secondary-btn:hover {
  border-color: var(--border-strong);
  background: var(--surface-1);
}

.danger-btn {
  border: 1px solid rgba(var(--color-danger-rgb), 0.24);
  background: rgba(var(--color-danger-rgb), 0.1);
  color: var(--color-seal);
}

.action-btn:hover,
.secondary-btn:hover,
.danger-btn:hover {
  transform: translateY(-1px);
}

.dialog-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 16px;
}

.dialog-control {
  width: 100%;
}

.empty-state {
  text-align: center;
  padding: 80px 20px;
  color: var(--color-text-muted, #909399);
}

.empty-state h3 {
  margin: 16px 0 8px;
  color: var(--color-text-primary, #1a1a1a);
}

[data-theme="dark"] .teach-assignments-page {
  background: var(--color-bg-base, #0f172a);
}

[data-theme="dark"] .tabs-nav,
[data-theme="dark"] .assignment-card,
[data-theme="dark"] .secondary-btn {
  background: var(--color-bg-surface, #1e293b);
}

[data-theme="dark"] .page-header {
  background: var(--color-bg-surface, #1e293b);
  box-shadow: var(--shadow-sm);
}

[data-theme="dark"] .tab.active,
[data-theme="dark"] .action-btn {
  background: var(--gradient-primary);
}

@media (max-width: 768px) {
  .teach-assignments-page {
    padding: 12px 16px 28px;
  }

  .page-header {
    padding: 16px;
  }

  .header-content {
    flex-direction: column;
    align-items: flex-start;
  }

  .header-side,
  .summary-strip {
    width: 100%;
  }

  .header-side {
    flex-direction: column;
    align-items: stretch;
  }

  .summary-strip {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .page-title {
    font-size: 1.5rem;
  }

  .page-subtitle {
    font-size: 0.875rem;
  }

  .header-btn,
  .tabs-nav,
  .tab {
    width: 100%;
  }

  .tabs-nav {
    display: flex;
  }

  .assignment-card,
  .assignment-stats,
  .card-actions,
  .dialog-grid {
    flex-direction: column;
    grid-template-columns: 1fr;
    align-items: stretch;
  }
}

.teach-assignments-page .page-header,
.teach-assignments-page .assignment-card,
.teach-assignments-page .summary-pill,
.teach-assignments-page .state-panel {
  background: var(--surface-1);
  color: var(--text-primary);
  border-color: var(--border-light);
}

.teach-assignments-page .ghost-btn,
.teach-assignments-page .row-action,
.teach-assignments-page .header-btn,
.teach-assignments-page .tab {
  background: var(--surface-2);
  color: var(--text-primary);
  border-color: var(--border-medium);
}
.teach-assignments-page .hero-kicker,
.teach-assignments-page .panel-kicker,
.teach-assignments-page .page-kicker,
.teach-assignments-page .filter-kicker {
  color: var(--primary);
}
.teach-assignments-page .primary-btn {
  background: var(--primary);
  color: var(--text-inverse);
}
</style>

<style>
.assignment-editor-dialog {
  --el-font-size-base: 0.875rem;
  --el-font-size-small: 0.8125rem;
  font-size: 1rem;
  overflow-wrap: anywhere;
}

.assignment-editor-dialog .el-form-item__label {
  height: auto;
  font-size: 0.875rem !important;
  line-height: 1.5;
}

.assignment-editor-dialog .el-textarea__inner,
.assignment-editor-dialog .el-select__wrapper,
.assignment-editor-dialog .el-button {
  font-size: 0.875rem;
}

.assignment-editor-dialog .el-button {
  height: auto;
  min-height: 2.5rem;
  white-space: normal;
}

.assignment-scope-popper {
  max-width: calc(100vw - 24px);
  box-sizing: border-box;
}

.assignment-scope-popper .el-select-dropdown {
  min-width: 0 !important;
  max-width: 100%;
}

.assignment-scope-popper .el-select-dropdown__item {
  height: auto;
  white-space: normal;
  overflow-wrap: anywhere;
  font-size: 0.875rem !important;
  line-height: 1.5 !important;
}

.assignment-scope-popper .el-select-dropdown__item.is-selected {
  background: #195d92 !important;
  color: #fff !important;
}
</style>
