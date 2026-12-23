<template>
  <AdminPageShell
    :kicker="t('admin.assignmentDetailPage.hero.kicker')"
    :title="t('admin.assignmentDetailPage.hero.title')"
    :description="t('admin.assignmentDetailPage.hero.description')"
  >
    <section class="detail-toolbar">
      <button
        type="button"
        class="ghost-btn"
        @click="router.push('/admin/assignments')"
      >
        {{ t("admin.assignmentDetailPage.actions.back") }}
      </button>
      <div class="toolbar-copy">
        <h2>
          {{
            assignment?.title ||
            t("admin.assignmentDetailPage.toolbar.titleFallback")
          }}
        </h2>
        <p>
          {{
            assignment?.courseTitle ||
            assignment?.courseName ||
            t("admin.assignmentDetailPage.toolbar.courseFallback")
          }}
          <span v-if="assignment?.deadline">
            ·
            {{
              t("admin.assignmentDetailPage.toolbar.deadline", {
                time: formatDate(assignment.deadline),
              })
            }}</span
          >
        </p>
      </div>
      <button
        type="button"
        class="danger-btn"
        :disabled="deleting"
        @click="deleteAssignment"
      >
        {{ t("admin.assignmentDetailPage.actions.delete") }}
      </button>
    </section>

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

    <section class="content-grid">
      <article class="panel-card">
        <div class="panel-head">
          <div>
            <span class="panel-kicker">{{
              t("admin.assignmentDetailPage.sections.submissions.kicker")
            }}</span>
            <h3>
              {{ t("admin.assignmentDetailPage.sections.submissions.title") }}
            </h3>
          </div>
          <button
            type="button"
            class="ghost-btn"
            :disabled="loadingSubmissions"
            @click="loadSubmissions"
          >
            {{ t("admin.assignmentDetailPage.actions.refresh") }}
          </button>
        </div>

        <div v-if="submissions.length" class="submission-table-shell">
          <el-table
            v-loading="loadingSubmissions"
            :data="submissions"
            stripe
            class="assignment-table"
            :row-class-name="getSubmissionRowClass"
            @row-click="selectSubmission"
          >
            <el-table-column
              :label="t('admin.assignmentDetailPage.columns.submissionId')"
              width="100"
            >
              <template #default="{ row }">#{{ row.id }}</template>
            </el-table-column>
            <el-table-column
              :label="t('admin.assignmentDetailPage.columns.student')"
              width="120"
            >
              <template #default="{ row }">{{
                t("admin.assignmentDetailPage.columns.studentValue", {
                  id: row.userId,
                })
              }}</template>
            </el-table-column>
            <el-table-column
              :label="t('admin.assignmentDetailPage.columns.answer')"
              min-width="280"
            >
              <template #default="{ row }">
                <div class="answer-preview">
                  <p>{{ getSubmissionAnswer(row) }}</p>
                  <a
                    v-if="getSubmissionAttachment(row)"
                    href="#"
                    @click.stop.prevent="openSubmissionAttachment(row)"
                  >
                    {{ t("admin.assignmentDetailPage.columns.attachment") }}
                  </a>
                </div>
              </template>
            </el-table-column>
            <el-table-column
              :label="t('admin.assignmentDetailPage.columns.createdAt')"
              min-width="160"
            >
              <template #default="{ row }">{{
                formatDate(row.createdAt)
              }}</template>
            </el-table-column>
            <el-table-column
              :label="t('admin.assignmentDetailPage.columns.score')"
              width="90"
            >
              <template #default="{ row }">{{ row.score ?? "-" }}</template>
            </el-table-column>
            <el-table-column
              :label="t('admin.assignmentDetailPage.columns.actions')"
              min-width="220"
            >
              <template #default="{ row }">
                <div class="row-actions">
                  <button
                    type="button"
                    class="row-action"
                    @click.stop="openScoreDialog(row)"
                  >
                    {{ t("admin.assignmentDetailPage.actions.score") }}
                  </button>
                  <button
                    type="button"
                    class="row-action"
                    :disabled="
                      aiGradingId === row.id || !getSubmissionContent(row)
                    "
                    @click.stop="runAiGrade(row)"
                  >
                    {{
                      aiGradingId === row.id
                        ? t("admin.assignmentDetailPage.actions.aiRunning")
                        : t("admin.assignmentDetailPage.actions.aiScore")
                    }}
                  </button>
                  <button
                    type="button"
                    class="row-action row-action--muted"
                    @click.stop="selectSubmission(row)"
                  >
                    {{ t("admin.assignmentDetailPage.actions.viewAnswer") }}
                  </button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div v-if="submissions.length" class="submission-card-stack">
          <article
            v-for="row in submissions"
            :key="row.id"
            class="submission-card"
            :class="{
              'is-selected': Number(row.id) === Number(selectedSubmissionId),
            }"
          >
            <div class="submission-card__head">
              <div>
                <span class="submission-card__id">#{{ row.id }}</span>
                <strong class="submission-card__student">
                  {{
                    t("admin.assignmentDetailPage.columns.studentValue", {
                      id: row.userId,
                    })
                  }}
                </strong>
              </div>
              <span class="submission-card__score">
                {{ row.score ?? "-" }}
              </span>
            </div>

            <div class="submission-card__meta">
              <span>{{ formatDate(row.createdAt) }}</span>
              <span>{{
                getSubmissionContent(row)
                  ? t("admin.assignmentDetailPage.columns.answer")
                  : t("admin.assignmentDetailPage.columns.emptyAnswer")
              }}</span>
              <span v-if="getSubmissionAttachment(row)">
                {{ t("admin.assignmentDetailPage.columns.attachment") }}
              </span>
            </div>

            <div class="submission-card__answer">
              <p>{{ getSubmissionAnswer(row) }}</p>
              <a
                v-if="getSubmissionAttachment(row)"
                href="#"
                @click.stop.prevent="openSubmissionAttachment(row)"
              >
                {{ t("admin.assignmentDetailPage.columns.attachment") }}
              </a>
            </div>

            <div class="submission-card__actions">
              <button
                type="button"
                class="row-action"
                @click.stop="openScoreDialog(row)"
              >
                {{ t("admin.assignmentDetailPage.actions.score") }}
              </button>
              <button
                type="button"
                class="row-action"
                :disabled="aiGradingId === row.id || !getSubmissionContent(row)"
                @click.stop="runAiGrade(row)"
              >
                {{
                  aiGradingId === row.id
                    ? t("admin.assignmentDetailPage.actions.aiRunning")
                    : t("admin.assignmentDetailPage.actions.aiScore")
                }}
              </button>
              <button
                type="button"
                class="row-action row-action--muted"
                @click.stop="selectSubmission(row)"
              >
                {{ t("admin.assignmentDetailPage.actions.viewAnswer") }}
              </button>
            </div>
          </article>
        </div>

        <section v-if="submissions.length" class="submission-detail-card">
          <template v-if="selectedSubmission">
            <div class="submission-detail-head">
              <div>
                <span class="panel-kicker">{{
                  t("admin.assignmentDetailPage.submissionDetail.kicker")
                }}</span>
                <h4>
                  {{
                    t("admin.assignmentDetailPage.submissionDetail.title", {
                      id: selectedSubmission.id,
                    })
                  }}
                </h4>
              </div>
              <button
                type="button"
                class="row-action row-action--muted"
                @click="loadAudits(selectedSubmission.id)"
              >
                {{ t("admin.assignmentDetailPage.actions.audit") }}
              </button>
            </div>
            <div class="submission-meta-grid">
              <span>{{
                t("admin.assignmentDetailPage.submissionDetail.student", {
                  id: selectedSubmission.userId,
                })
              }}</span>
              <span>{{
                t("admin.assignmentDetailPage.submissionDetail.submittedAt", {
                  time: formatDate(selectedSubmission.createdAt),
                })
              }}</span>
              <span>{{
                t("admin.assignmentDetailPage.submissionDetail.score", {
                  score: selectedSubmission.score ?? "-",
                })
              }}</span>
            </div>
            <div class="submission-answer-full">
              <span class="detail-label">{{
                t("admin.assignmentDetailPage.submissionDetail.content")
              }}</span>
              <p
                :class="{
                  'muted-answer': !getSubmissionContent(selectedSubmission),
                }"
              >
                {{
                  getSubmissionContent(selectedSubmission) ||
                  t("admin.assignmentDetailPage.submissionDetail.emptyContent")
                }}
              </p>
              <a
                v-if="getSubmissionAttachment(selectedSubmission)"
                href="#"
                @click.prevent="openSubmissionAttachment(selectedSubmission)"
              >
                {{
                  t(
                    "admin.assignmentDetailPage.submissionDetail.openAttachment",
                  )
                }}
              </a>
            </div>
          </template>
          <div v-else class="submission-detail-empty">
            <FileCheck2 :size="18" />
            <p>
              {{ t("admin.assignmentDetailPage.submissionDetail.emptyTitle") }}
            </p>
          </div>
        </section>

        <div v-else class="panel-empty">
          <FileCheck2 :size="20" />
          <p>
            {{
              loadingSubmissions
                ? t("admin.assignmentDetailPage.states.loadingSubmissions")
                : t("admin.assignmentDetailPage.states.emptySubmissions")
            }}
          </p>
        </div>
      </article>

      <article class="panel-card">
        <div class="panel-head">
          <div>
            <span class="panel-kicker">{{
              t("admin.assignmentDetailPage.sections.audit.kicker")
            }}</span>
            <h3>{{ t("admin.assignmentDetailPage.sections.audit.title") }}</h3>
          </div>
          <button
            type="button"
            class="ghost-btn"
            :disabled="loadingAudits"
            @click="loadAudits(auditSubmissionId)"
          >
            {{ t("admin.assignmentDetailPage.actions.refresh") }}
          </button>
        </div>

        <div class="audit-filter">
          <label>{{ t("admin.assignmentDetailPage.audit.filterLabel") }}</label>
          <el-input
            v-model="auditSubmissionId"
            :placeholder="t('admin.assignmentDetailPage.audit.placeholder')"
            clearable
          />
          <button
            type="button"
            class="ghost-btn"
            @click="loadAudits(auditSubmissionId)"
          >
            {{ t("admin.assignmentDetailPage.actions.query") }}
          </button>
        </div>

        <div v-if="loadingAudits" class="panel-empty">
          <Clock3 :size="20" />
          <p>{{ t("admin.assignmentDetailPage.states.loadingAudits") }}</p>
        </div>

        <ul v-else-if="audits.length" class="audit-list">
          <li v-for="item in audits" :key="item.id" class="audit-item">
            <div class="audit-head">
              <strong>{{ item.action }}</strong>
              <span>{{ formatDate(item.createdAt) }}</span>
            </div>
            <p class="audit-meta">
              {{
                t("admin.assignmentDetailPage.audit.metaAction", {
                  id: item.submissionId,
                  operator: item.operatorName || item.operatorId || "-",
                })
              }}
            </p>
            <p class="audit-meta">
              {{
                t("admin.assignmentDetailPage.audit.metaScore", {
                  before: item.beforeScore ?? "-",
                  after: item.afterScore ?? "-",
                })
              }}
            </p>
            <p v-if="item.message" class="audit-message">{{ item.message }}</p>
          </li>
        </ul>

        <div v-else class="panel-empty">
          <ShieldCheck :size="20" />
          <p>{{ t("admin.assignmentDetailPage.states.emptyAudits") }}</p>
        </div>
      </article>
    </section>

    <el-dialog
      v-model="scoreDialogVisible"
      width="420px"
      :title="t('admin.assignmentDetailPage.dialog.title')"
    >
      <el-form label-position="top">
        <el-form-item
          :label="t('admin.assignmentDetailPage.dialog.scoreLabel')"
        >
          <el-input-number
            v-model="scoreForm.score"
            :aria-label="t('admin.assignmentDetailPage.dialog.scoreLabel')"
            :min="0"
            :max="100"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="closeScoreDialog">{{
          t("common.cancel")
        }}</el-button>
        <el-button type="primary" :loading="scoring" @click="submitScore">{{
          t("admin.assignmentDetailPage.actions.saveScore")
        }}</el-button>
      </template>
    </el-dialog>
  </AdminPageShell>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useRoute, useRouter } from "vue-router";
import dayjs from "dayjs";
import { Clock3, FileCheck2, ShieldCheck } from "lucide-vue-next";
import AdminPageShell from "@/components/admin/AdminPageShell.vue";
import http from "@/api/http";
import { useAuthStore } from "@/store/auth";
import notify, { confirmAction } from "@/utils/notify";
import { openProtectedAsset } from "@/utils/protectedAsset";

const { t } = useI18n();
const route = useRoute();
const router = useRouter();
const auth = useAuthStore();
const accountScope = computed(() => {
  const id = auth.profile?.id ?? auth.profile?.userId;
  return auth.token && id != null && auth.isAdmin
    ? `${id}:${auth.profile?.role}`
    : "";
});
let scopeRevision = 0;
let submissionsRevision = 0;
let auditsRevision = 0;
let scopeController;
let submissionsController;
let auditsController;
let disposed = false;
const currentScope = (revision) =>
  !disposed && revision === scopeRevision && !!accountScope.value;
const validScope = () =>
  currentScope(scopeRevision) &&
  Number.isSafeInteger(assignmentId.value) &&
  assignmentId.value > 0;

const assignmentId = computed(() => Number(route.params.id));
const assignment = ref(null);
const submissions = ref([]);
const audits = ref([]);
const loadingSubmissions = ref(false);
const loadingAudits = ref(false);
const scoring = ref(false);
const deleting = ref(false);
const aiGradingId = ref(null);
const auditSubmissionId = ref("");
const selectedSubmissionId = ref(null);
const scoreDialogVisible = ref(false);
const scoreTarget = ref(null);
const scoreForm = ref({ score: 60 });

const gradedCount = computed(
  () =>
    submissions.value.filter(
      (item) => item.score !== null && item.score !== undefined,
    ).length,
);
const ungradedCount = computed(() =>
  Math.max(0, submissions.value.length - gradedCount.value),
);
const selectedSubmission = computed(
  () =>
    submissions.value.find(
      (item) => Number(item.id) === Number(selectedSubmissionId.value),
    ) || null,
);

const summaryCards = computed(() => [
  {
    label: t("admin.assignmentDetailPage.summary.submissions.label"),
    value: submissions.value.length,
    hint: t("admin.assignmentDetailPage.summary.submissions.hint"),
  },
  {
    label: t("admin.assignmentDetailPage.summary.graded.label"),
    value: gradedCount.value,
    hint: t("admin.assignmentDetailPage.summary.graded.hint"),
  },
  {
    label: t("admin.assignmentDetailPage.summary.pending.label"),
    value: ungradedCount.value,
    hint: t("admin.assignmentDetailPage.summary.pending.hint"),
  },
  {
    label: t("admin.assignmentDetailPage.summary.audits.label"),
    value: audits.value.length,
    hint: t("admin.assignmentDetailPage.summary.audits.hint"),
  },
]);

const formatDate = (value) =>
  value ? dayjs(value).format("YYYY-MM-DD HH:mm") : "-";
const getSubmissionContent = (row = {}) => {
  const value = [
    row.content,
    row.answer,
    row.text,
    row.remark,
    row.answerText,
    row.submitContent,
    row.submissionContent,
  ].find((item) => item !== null && item !== undefined && String(item).trim());
  return value ? String(value).trim() : "";
};

const getSubmissionAttachment = (row = {}) =>
  row.attachmentUrl ||
  row.fileUrl ||
  row.filePath ||
  row.attachment ||
  row.attachmentPath ||
  "";

const openSubmissionAttachment = async (row) => {
  const revision = scopeRevision;
  const url = getSubmissionAttachment(row);
  if (!url || !validScope()) return;
  try {
    await openProtectedAsset(url);
  } catch (error) {
    if (currentScope(revision))
      notify.error(
        error.response?.data?.msg ||
          t("admin.assignmentDetailPage.messages.attachmentFailed"),
      );
  }
};

const getSubmissionAnswer = (row = {}) => {
  const value = getSubmissionContent(row);
  if (!value) return t("admin.assignmentDetailPage.columns.emptyAnswer");
  return String(value).replace(/\s+/g, " ").slice(0, 120);
};

const getSubmissionRowClass = ({ row }) =>
  Number(row.id) === Number(selectedSubmissionId.value)
    ? "selected-submission-row"
    : "";

const selectSubmission = async (row = {}) => {
  if (!row?.id) return;
  selectedSubmissionId.value = row.id;
  auditSubmissionId.value = String(row.id);
  await loadAudits(row.id);
};

const loadAssignmentMeta = async () => {
  if (!validScope()) return;
  const revision = scopeRevision;
  const id = assignmentId.value;
  try {
    const { data } = await http.get("/api/assignments/teaching", {
      signal: scopeController.signal,
      silentHttpError: true,
    });
    if (!currentScope(revision)) return;
    const list = Array.isArray(data?.data) ? data.data : [];
    assignment.value = list.find((item) => Number(item.id) === id) || null;
  } catch {
    if (currentScope(revision)) assignment.value = null;
  }
};

const loadSubmissions = async () => {
  if (!validScope()) return;
  const revision = scopeRevision;
  const requestRevision = ++submissionsRevision;
  submissionsController?.abort();
  submissionsController = new window.AbortController();
  loadingSubmissions.value = true;
  try {
    const { data } = await http.get(
      `/api/assignments/${assignmentId.value}/submissions`,
      { silentHttpError: true, signal: submissionsController.signal },
    );
    if (!currentScope(revision) || requestRevision !== submissionsRevision)
      return;
    submissions.value = Array.isArray(data?.data) ? data.data : [];
    if (
      !submissions.value.some(
        (item) => Number(item.id) === Number(selectedSubmissionId.value),
      )
    ) {
      selectedSubmissionId.value = submissions.value[0]?.id ?? null;
      auditSubmissionId.value = selectedSubmissionId.value
        ? String(selectedSubmissionId.value)
        : "";
    }
  } catch (error) {
    if (!currentScope(revision) || requestRevision !== submissionsRevision)
      return;
    submissions.value = [];
    selectedSubmissionId.value = null;
    console.warn("[AdminAssignmentDetail] submissions load failed", error);
  } finally {
    if (currentScope(revision) && requestRevision === submissionsRevision)
      loadingSubmissions.value = false;
  }
};

const loadAudits = async (submissionId = null) => {
  if (!validScope()) return;
  const revision = scopeRevision;
  const requestRevision = ++auditsRevision;
  auditsController?.abort();
  auditsController = new window.AbortController();
  audits.value = [];
  loadingAudits.value = true;
  try {
    const params = { page: 1, size: 20 };
    const normalized = Number(submissionId);
    if (Number.isFinite(normalized) && normalized > 0) {
      params.submissionId = normalized;
      auditSubmissionId.value = String(normalized);
    } else {
      auditSubmissionId.value = "";
    }
    const { data } = await http.get(
      `/api/assignments/${assignmentId.value}/audits`,
      { params, silentHttpError: true, signal: auditsController.signal },
    );
    if (!currentScope(revision) || requestRevision !== auditsRevision) return;
    audits.value = Array.isArray(data?.data?.records) ? data.data.records : [];
  } catch (error) {
    if (!currentScope(revision) || requestRevision !== auditsRevision) return;
    audits.value = [];
    console.warn("[AdminAssignmentDetail] audits load failed", error);
  } finally {
    if (currentScope(revision) && requestRevision === auditsRevision)
      loadingAudits.value = false;
  }
};

const openScoreDialog = (item) => {
  if (!validScope() || scoring.value) return;
  scoreTarget.value = item;
  scoreForm.value.score = Number.isFinite(Number(item.score))
    ? Number(item.score)
    : 60;
  scoreDialogVisible.value = true;
};

const closeScoreDialog = () => {
  scoreDialogVisible.value = false;
  scoreTarget.value = null;
};

const submitScore = async () => {
  if (!scoreTarget.value || scoring.value || !validScope()) return;
  const revision = scopeRevision;
  const submissionId = scoreTarget.value.id;
  scoring.value = true;
  try {
    await http.put(
      `/api/submissions/${submissionId}/score`,
      {
        score: Number(scoreForm.value.score),
      },
      { signal: scopeController.signal, silentHttpError: true },
    );
    if (!currentScope(revision)) return;
    notify.success(t("admin.assignmentDetailPage.messages.scoreSaved"));
    closeScoreDialog();
    await Promise.all([
      loadSubmissions(),
      ...(Number(auditSubmissionId.value) === Number(submissionId)
        ? [loadAudits(submissionId)]
        : []),
    ]);
  } catch (error) {
    if (!currentScope(revision)) return;
    notify.error(
      error.response?.data?.msg ||
        t("admin.assignmentDetailPage.messages.scoreSaveFailed"),
    );
  } finally {
    if (currentScope(revision)) scoring.value = false;
  }
};

const runAiGrade = async (item) => {
  if (!validScope() || aiGradingId.value !== null) return;
  const revision = scopeRevision;
  const content = getSubmissionContent(item);
  if (!content) {
    notify.warning(t("admin.assignmentDetailPage.messages.aiContentRequired"));
    return;
  }
  aiGradingId.value = item.id;
  try {
    await http.post(
      "/api/ai/grade",
      {
        assignmentId: assignmentId.value,
        userId: item.userId,
        content,
        submissionId: item.id,
        rubric: assignment.value?.description || "",
        maxScore: 100,
      },
      { signal: scopeController.signal, silentHttpError: true },
    );
    if (!currentScope(revision)) return;
    notify.success(t("admin.assignmentDetailPage.messages.aiCompleted"));
    await Promise.all([
      loadSubmissions(),
      ...(Number(auditSubmissionId.value) === Number(item.id)
        ? [loadAudits(item.id)]
        : []),
    ]);
  } catch (error) {
    if (!currentScope(revision)) return;
    notify.error(
      error.response?.data?.msg ||
        t("admin.assignmentDetailPage.messages.aiFailed"),
    );
  } finally {
    if (currentScope(revision)) aiGradingId.value = null;
  }
};

const deleteAssignment = async () => {
  if (!validScope() || deleting.value) return;
  const revision = scopeRevision;
  const id = assignmentId.value;
  deleting.value = true;
  const confirmed = await confirmAction(
    t("admin.assignmentDetailPage.messages.deleteConfirm"),
  );
  if (!currentScope(revision)) return;
  if (!confirmed) {
    deleting.value = false;
    return;
  }
  try {
    await http.delete(`/api/assignments/${id}`, {
      signal: scopeController.signal,
      silentHttpError: true,
    });
    if (!currentScope(revision)) return;
    notify.success(t("admin.assignmentDetailPage.messages.deleted"));
    router.push("/admin/assignments");
  } catch (error) {
    if (!currentScope(revision)) return;
    notify.error(
      error.response?.data?.msg ||
        t("admin.assignmentDetailPage.messages.deleteFailed"),
    );
  } finally {
    if (currentScope(revision)) deleting.value = false;
  }
};

const invalidateScope = () => {
  scopeRevision++;
  scopeController?.abort();
  submissionsController?.abort();
  auditsController?.abort();
};
watch(
  [assignmentId, accountScope],
  async () => {
    invalidateScope();
    assignment.value = null;
    submissions.value = [];
    audits.value = [];
    selectedSubmissionId.value = null;
    auditSubmissionId.value = "";
    loadingSubmissions.value = false;
    loadingAudits.value = false;
    scoring.value = false;
    deleting.value = false;
    aiGradingId.value = null;
    closeScoreDialog();
    if (!validScope()) return;
    scopeController = new window.AbortController();
    const revision = scopeRevision;
    const auditRevision = auditsRevision;
    await Promise.all([loadAssignmentMeta(), loadSubmissions()]);
    if (currentScope(revision) && auditRevision === auditsRevision)
      await loadAudits(selectedSubmissionId.value);
  },
  { immediate: true, flush: "sync" },
);
onBeforeUnmount(() => {
  disposed = true;
  invalidateScope();
});
</script>

<style scoped>
.detail-toolbar,
.summary-card,
.panel-card {
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  background: var(--surface-1);
  box-shadow: 0 18px 34px rgba(17, 32, 51, 0.08);
}

.detail-toolbar {
  display: grid;
  grid-template-columns: auto 1fr auto;
  gap: 16px;
  align-items: center;
  padding: 16px 20px;
  border-radius: var(--radius-card);
}

.toolbar-copy h2,
.toolbar-copy p {
  margin: 0;
}

.toolbar-copy p {
  margin-top: 6px;
  color: var(--color-text-muted);
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.summary-card {
  border-radius: var(--radius-card);
  padding: 16px 20px;
}

.summary-label {
  display: block;
  font-size: 12px;
  color: var(--color-text-muted);
}

.summary-value {
  display: block;
  margin-top: 10px;
  font-size: 26px;
  color: var(--color-text);
}

.summary-hint {
  margin: 10px 0 0;
  color: var(--color-text-secondary);
  line-height: 1.6;
}

.content-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(360px, 420px);
  gap: 16px;
  align-items: start;
  max-width: 100%;
  overflow: visible;
}

.panel-card {
  min-width: 0;
  border-radius: var(--radius-card);
  padding: 20px;
  overflow: visible;
}

.submission-table-shell {
  min-width: 0;
  overflow-x: auto;
  scrollbar-gutter: stable both-edges;
}

.submission-card-stack {
  display: none;
  flex-direction: column;
  gap: 12px;
  margin-top: 2px;
}

.submission-card {
  padding: 16px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: var(--radius-md);
  background: var(--surface-2);
  box-shadow: 0 12px 24px rgba(17, 32, 51, 0.06);
}

.submission-card.is-selected {
  border-color: rgba(var(--color-primary-rgb), 0.28);
  background: rgba(var(--color-primary-rgb), 0.06);
}

.submission-card__head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: flex-start;
}

.submission-card__id {
  display: block;
  color: var(--color-text-muted);
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.12em;
  text-transform: uppercase;
}

.submission-card__student {
  display: block;
  margin-top: 4px;
  color: var(--color-text);
  font-size: 15px;
  line-height: 1.4;
}

.submission-card__score {
  flex: 0 0 auto;
  min-width: 46px;
  padding: 7px 10px;
  border-radius: 999px;
  background: rgba(var(--color-primary-rgb), 0.1);
  color: var(--color-primary);
  font-size: 13px;
  font-weight: 800;
  text-align: center;
}

.submission-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}

.submission-card__meta span {
  display: inline-flex;
  align-items: center;
  min-height: 28px;
  padding: 0 10px;
  border-radius: 999px;
  background: var(--surface-2);
  color: var(--color-text-secondary);
  font-size: 12px;
}

.submission-card__answer {
  margin-top: 12px;
  padding: 12px;
  border-radius: var(--radius-md);
  background: var(--surface-1);
}

.submission-card__answer p {
  display: -webkit-box;
  margin: 0;
  overflow: hidden;
  color: var(--color-text);
  line-height: 1.6;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
}

.submission-card__answer a {
  display: inline-flex;
  margin-top: 10px;
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 700;
}

.submission-card__actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  margin-top: 12px;
}

.submission-card__actions .row-action {
  width: 100%;
}

.submission-card__actions .row-action--muted {
  grid-column: 1 / -1;
}

.assignment-table {
  width: 100%;
  min-width: 980px;
}

.panel-head {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: center;
  margin-bottom: 16px;
}

.panel-kicker {
  display: inline-flex;
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.18em;
  text-transform: uppercase;
  color: rgba(var(--color-primary-rgb), 0.68);
}

.panel-head h3 {
  margin: 6px 0 0;
  font-size: 20px;
}

.ghost-btn,
.danger-btn {
  min-height: 40px;
  padding: 0 16px;
  border-radius: 12px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.14);
  background: var(--surface-2);
  color: var(--color-text);
  cursor: pointer;
}

.danger-btn {
  border-color: rgba(220, 38, 38, 0.16);
  background: rgba(254, 242, 242, 0.92);
  color: #b91c1c;
}

.audit-filter {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 12px;
  align-items: center;
  margin-bottom: 16px;
}

.audit-filter label {
  grid-column: 1 / -1;
  min-width: 0;
  color: var(--color-text-secondary);
  font-size: 13px;
  font-weight: 700;
  line-height: 1.4;
  white-space: normal;
}

.audit-filter :deep(.el-input) {
  min-width: 0;
}

.audit-filter :deep(.el-input__wrapper) {
  min-height: 44px;
  border-radius: 12px;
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
  min-height: 44px;
  padding: 0 12px;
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

.row-action:disabled {
  cursor: not-allowed;
  opacity: 0.55;
  transform: none;
}

.row-action--muted {
  color: var(--color-text-secondary);
  background: var(--surface-2);
}

.answer-preview {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.answer-preview p {
  display: -webkit-box;
  margin: 0;
  overflow: hidden;
  color: var(--color-text);
  line-height: 1.55;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.answer-preview a {
  width: fit-content;
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 700;
}

.submission-detail-card {
  margin-top: 16px;
  padding: 16px;
  border: 1px solid rgba(var(--color-primary-rgb), 0.12);
  border-radius: var(--radius-card);
  background: var(--surface-2);
}

.submission-detail-head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: center;
}

.submission-detail-head h4 {
  margin: 6px 0 0;
  color: var(--color-text);
  font-size: 17px;
}

.submission-meta-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-top: 14px;
}

.submission-meta-grid span {
  min-width: 0;
  padding: 8px 12px;
  border-radius: var(--radius-md);
  background: var(--surface-1);
  color: var(--color-text-secondary);
  font-size: 13px;
}

.submission-answer-full {
  margin-top: 14px;
  padding: 16px;
  border-radius: var(--radius-md);
  background: var(--surface-1);
}

.detail-label {
  display: block;
  margin-bottom: 8px;
  color: var(--color-text-muted);
  font-size: 12px;
  font-weight: 700;
}

.submission-answer-full p {
  margin: 0;
  color: var(--color-text);
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

.submission-answer-full a {
  display: inline-flex;
  margin-top: 12px;
  color: var(--color-primary);
  font-size: 13px;
  font-weight: 700;
}

.muted-answer,
.submission-detail-empty {
  color: var(--color-text-muted);
}

.submission-detail-empty {
  display: flex;
  gap: 8px;
  align-items: center;
}

.submission-detail-empty p {
  margin: 0;
}

:deep(.selected-submission-row td.el-table__cell) {
  background: rgba(var(--color-primary-rgb), 0.08) !important;
}

.audit-list {
  list-style: none;
  padding: 0;
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.audit-item {
  border: 1px solid rgba(var(--color-primary-rgb), 0.1);
  border-radius: var(--radius-md);
  padding: 16px;
  background: var(--surface-2);
}

.audit-head {
  display: flex;
  justify-content: space-between;
  gap: 8px;
}

.audit-meta,
.audit-message {
  margin: 6px 0 0;
  color: var(--color-text-secondary);
  line-height: 1.6;
}

.panel-empty {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  color: var(--color-text-secondary);
  padding: 8px 4px;
}

.panel-empty p {
  margin: 0;
}

@media (max-width: 1100px) {
  .summary-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 1500px) {
  .content-grid {
    grid-template-columns: 1fr;
    overflow: visible;
  }
}

@media (max-width: 768px) {
  .detail-toolbar,
  .summary-grid,
  .submission-meta-grid {
    grid-template-columns: 1fr;
  }

  .audit-filter {
    grid-template-columns: 1fr;
  }

  .submission-table-shell {
    display: none;
  }

  .submission-card-stack {
    display: flex;
  }

  .submission-card__actions {
    grid-template-columns: 1fr;
  }

  .submission-card__actions .row-action--muted {
    grid-column: auto;
  }

  .submission-detail-head {
    flex-direction: column;
    align-items: stretch;
  }

  .submission-detail-card {
    padding: 16px;
  }
}
</style>
