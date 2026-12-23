<template>
  <div class="peer-review-submit-page">
    <el-page-header title="返回" content="互评提交" @back="goBack" />

    <el-card v-if="loading" v-loading="loading" class="loading-card">
      <div style="height: 200px"></div>
    </el-card>

    <section
      v-else-if="loadError"
      class="peer-state peer-state--error"
      role="alert"
      data-testid="peer-review-submit-error"
    >
      <p>{{ t("studentPeerReview.submit.loadError") }}</p>
      <el-button
        type="primary"
        plain
        :loading="loading"
        @click="fetchAssignment"
      >
        {{ t("studentPeerReview.actions.retry") }}
      </el-button>
    </section>

    <div v-else-if="assignment" class="content-container">
      <section v-if="resultUnknown" role="alert" class="peer-state">
        <p>{{ t("studentPeerReview.submit.unknown") }}</p>
        <el-button :disabled="submitting" @click="checkReviewResult">{{
          t("studentPeerReview.actions.retry")
        }}</el-button>
      </section>
      <section
        v-if="isClosed"
        class="peer-state peer-state--closed"
        role="status"
        data-testid="peer-review-submit-closed"
      >
        {{ t("studentPeerReview.submit.closed") }}
      </section>
      <section
        v-else-if="assignment.submitted"
        class="peer-state peer-state--submitted"
        role="status"
        data-testid="peer-review-submit-submitted"
      >
        {{ t("studentPeerReview.submit.submitted") }}
      </section>

      <el-card class="assignment-info">
        <template #header>
          <div class="card-header">
            <span>{{ t("studentPeerReview.submit.assignmentInfo") }}</span>
          </div>
        </template>
        <div class="info-grid">
          <div class="info-item">
            <span class="label">作业标题：</span>
            <span class="value">{{ assignment.assignmentTitle }}</span>
          </div>
          <div class="info-item">
            <span class="label">评分上限：</span>
            <span class="value">{{ assignment.maxScore }} 分</span>
          </div>
          <div class="info-item">
            <span class="label">提交时间：</span>
            <span class="value">{{
              formatDateTime(assignment.submittedAt)
            }}</span>
          </div>
        </div>
      </el-card>

      <el-card class="assignment-content">
        <template #header>
          <div class="card-header">
            <span>{{ t("studentPeerReview.submit.assignmentContent") }}</span>
          </div>
        </template>
        <div class="content-text">
          {{ assignment.content || "暂无提交内容" }}
        </div>
        <div v-if="assignment.rubric" class="rubric-panel">
          <h4>评分标准</h4>
          <p>{{ assignment.rubric }}</p>
        </div>
      </el-card>

      <el-card class="review-form">
        <template #header>
          <div class="card-header">
            <span>{{ t("studentPeerReview.submit.reviewForm") }}</span>
          </div>
        </template>
        <el-form
          ref="formRef"
          :model="reviewForm"
          :rules="formRules"
          label-width="100px"
          label-position="top"
        >
          <el-form-item :label="`评分（0-${scoreMax}分）`" prop="score">
            <div class="score-control">
              <div class="score-control__header">
                <output
                  :id="scoreInfoId"
                  class="score-control__output"
                  aria-live="polite"
                >
                  {{ scoreSummary }}
                </output>
                <span class="score-control__limit">满分 {{ scoreMax }} 分</span>
              </div>
              <input
                v-model.number="reviewForm.score"
                class="score-control__range"
                type="range"
                :disabled="!canEdit || submitting || confirming"
                :min="0"
                :max="scoreMax"
                step="1"
                :aria-describedby="`${scoreInfoId} ${scoreHintId}`"
                :aria-label="`互评评分，范围 0-${scoreMax} 分`"
                @change="clampScore"
              />
              <p :id="scoreHintId" class="score-control__hint">
                {{ t("studentPeerReview.submit.scoreHint") }}
              </p>
              <div class="quick-score-grid" role="group" aria-label="快速评分">
                <button
                  v-for="option in quickScoreOptions"
                  :key="option.value"
                  type="button"
                  class="quick-score-btn"
                  :class="{ 'is-active': reviewForm.score === option.value }"
                  :aria-pressed="reviewForm.score === option.value"
                  :disabled="!canEdit || submitting || confirming"
                  @click="setScore(option.value)"
                >
                  <span class="quick-score-btn__label">{{ option.label }}</span>
                  <span class="quick-score-btn__value"
                    >{{ option.value }} 分</span
                  >
                </button>
              </div>
            </div>
          </el-form-item>

          <el-form-item label="评语" prop="comment">
            <el-input
              v-model="reviewForm.comment"
              type="textarea"
              :rows="8"
              :disabled="!canEdit || submitting || confirming"
              placeholder="请输入您的评语，包括优点、不足和改进建议..."
              maxlength="1000"
              show-word-limit
            />
          </el-form-item>

          <el-form-item>
            <el-button
              type="primary"
              size="large"
              :loading="submitting"
              :disabled="!canEdit || submitting"
              @click="submitReview"
            >
              {{
                assignment.submitted
                  ? t("studentPeerReview.submit.submitted")
                  : t("studentPeerReview.actions.submit")
              }}
            </el-button>
            <el-button size="large" @click="goBack">取消</el-button>
          </el-form-item>
        </el-form>
      </el-card>
    </div>

    <div v-else class="peer-empty" data-testid="peer-review-submit-empty">
      <ClipboardList aria-hidden="true" class="peer-empty__icon" />
      <p>未找到可提交的互评任务</p>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, onBeforeUnmount, onMounted, watch } from "vue";
import {
  useRouter,
  useRoute,
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
} from "vue-router";
import { ElMessage, ElMessageBox } from "element-plus";
import { ClipboardList } from "lucide-vue-next";
import http from "@/api/http";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "@/store/auth";

const auth = useAuthStore();
const router = useRouter();
const route = useRoute();
const { t } = useI18n();
const formRef = ref(null);

const loading = ref(false);
const submitting = ref(false);
const confirming = ref(false);
const loadError = ref(false);
const resultUnknown = ref(false);
let initialReview = "";
const assignment = ref(null);
const scoreInfoId = "peer-review-score-info";
const scoreHintId = "peer-review-score-hint";
const canEdit = computed(
  () =>
    Boolean(assignment.value) &&
    !assignment.value.submitted &&
    !isClosed.value &&
    !resultUnknown.value,
);
const isClosed = computed(
  () =>
    assignment.value?.taskStatus != null &&
    assignment.value.taskStatus !== "OPEN",
);

const reviewForm = ref({
  score: 80,
  comment: "",
});

const scoreMax = computed(() =>
  Math.max(0, Number(assignment.value?.maxScore ?? 100)),
);

const normalizeScore = (value) => {
  const numeric = Number(value);
  if (Number.isNaN(numeric)) {
    return reviewForm.value.score;
  }

  return Math.min(scoreMax.value, Math.max(0, Math.round(numeric)));
};

const clampScore = () => {
  reviewForm.value.score = normalizeScore(reviewForm.value.score);
};

const setScore = (value) => {
  reviewForm.value.score = normalizeScore(value);
};

const quickScoreOptions = computed(() => {
  const max = scoreMax.value;
  const options = [
    { value: 0, label: "起步" },
    { value: Math.round(max * 0.6), label: "及格" },
    { value: Math.round(max * 0.8), label: "良好" },
    { value: max, label: "满分" },
  ];

  const seen = new Set();
  return options
    .map((option) => ({ ...option, value: normalizeScore(option.value) }))
    .filter((option) => {
      if (seen.has(option.value)) return false;
      seen.add(option.value);
      return true;
    });
});

const scoreSummary = computed(() => {
  return `当前 ${reviewForm.value.score} 分，满分 ${scoreMax.value} 分`;
});

const formRules = {
  score: [
    { required: true, message: "请输入评分", trigger: "change" },
    {
      validator: (_rule, value, callback) => {
        if (value < 0 || value > scoreMax.value) {
          callback(new Error(`评分范围0-${scoreMax.value}`));
          return;
        }
        callback();
      },
      trigger: "change",
    },
  ],
  comment: [
    { required: true, message: "请输入评语", trigger: "blur" },
    { min: 10, message: "评语至少10个字", trigger: "blur" },
  ],
};

let fetchRequestId = 0;
const fetchAssignment = async () => {
  const requestId = ++fetchRequestId;
  submitting.value = false;
  confirming.value = false;
  const taskId = String(route.params.id ?? "");
  const submissionId = String(route.query.submissionId ?? "");
  resultUnknown.value = false;
  assignment.value = null;
  reviewForm.value = { score: 80, comment: "" };
  loadError.value = false;
  if (!auth.isAuthenticated) {
    loading.value = false;
    return;
  }
  if (!taskId || !submissionId) {
    loading.value = false;
    loadError.value = true;
    ElMessage.error(t("studentPeerReview.submit.invalidRoute"));
    return;
  }

  loading.value = true;
  try {
    const response = await http.get("/api/peer-review/my-tasks");
    if (requestId !== fetchRequestId) return;
    if (response.data.code === 0) {
      const tasks = response.data.data || [];
      assignment.value =
        tasks.find(
          (task) =>
            String(task.taskId) === String(taskId) &&
            String(task.submissionId) === String(submissionId),
        ) || null;
      if (assignment.value) {
        reviewForm.value = {
          score: assignment.value.submitted
            ? assignment.value.score
            : normalizeScore(Math.min(80, scoreMax.value)),
          comment: assignment.value.submitted
            ? assignment.value.comment || ""
            : "",
        };
        initialReview = JSON.stringify(reviewForm.value);
      }
    } else {
      loadError.value = true;
      ElMessage.error(response.data.msg || "获取作业信息失败");
    }
  } catch (error) {
    if (requestId !== fetchRequestId) return;
    loadError.value = true;
    console.error("Failed to fetch assignment:", error);
    ElMessage.error("获取作业信息失败");
  } finally {
    if (requestId === fetchRequestId) loading.value = false;
  }
};

watch(
  () => [route.params.id, route.query.submissionId],
  () => {
    fetchAssignment();
  },
);

onBeforeUnmount(() => {
  fetchRequestId += 1;
});

const submitReview = async () => {
  if (!formRef.value || !canEdit.value || submitting.value || confirming.value)
    return;
  const revision = fetchRequestId;
  const isCurrent = () => revision === fetchRequestId;
  confirming.value = true;
  const routeTaskId = String(route.params.id ?? "");
  const routeSubmissionId = String(route.query.submissionId ?? "");
  const snapshot = {
    taskId: routeTaskId,
    submissionId: String(assignment.value.submissionId),
    score: reviewForm.value.score,
    comment: reviewForm.value.comment,
  };
  if (snapshot.submissionId !== routeSubmissionId) {
    confirming.value = false;
    return;
  }

  let valid = false;
  try {
    valid = await formRef.value.validate();
  } catch {
    if (isCurrent()) confirming.value = false;
    return;
  }
  if (!isCurrent()) return;
  if (!valid || !canEdit.value || submitting.value) {
    confirming.value = false;
    return;
  }

  try {
    await ElMessageBox.confirm(
      t("studentPeerReview.submit.confirmMessage"),
      t("studentPeerReview.submit.confirmTitle"),
      {
        confirmButtonText: t("studentPeerReview.submit.confirmAction"),
        cancelButtonText: t("studentPeerReview.actions.cancel"),
        type: "warning",
        customClass: "student-peer-confirm",
      },
    );
  } catch {
    return;
  } finally {
    if (isCurrent()) confirming.value = false;
  }

  if (
    !isCurrent() ||
    !canEdit.value ||
    submitting.value ||
    String(route.params.id ?? "") !== snapshot.taskId ||
    String(route.query.submissionId ?? "") !== snapshot.submissionId
  ) {
    return;
  }

  submitting.value = true;
  try {
    const taskId = snapshot.taskId;
    const response = await http.post(`/api/peer-review/${taskId}/submit`, {
      submissionId: Number(snapshot.submissionId),
      score: snapshot.score,
      comment: snapshot.comment,
    });

    if (!isCurrent()) return;
    if (response.data.code === 0) {
      ElMessage.success(t("studentPeerReview.submit.success"));
      if (
        String(route.params.id ?? "") === snapshot.taskId &&
        String(route.query.submissionId ?? "") === snapshot.submissionId
      ) {
        assignment.value = { ...assignment.value, submitted: true };
        reviewForm.value = { score: snapshot.score, comment: snapshot.comment };
        initialReview = JSON.stringify(reviewForm.value);
      }
    } else {
      ElMessage.error(
        response.data.msg || t("studentPeerReview.submit.failed"),
      );
    }
  } catch (error) {
    if (!isCurrent()) return;
    console.error("Failed to submit review:", error);
    // The request may have committed before the client observed the error.
    // Re-read the scoped task before allowing another submission attempt.
    resultUnknown.value = true;
    if (await recoverReview(snapshot, isCurrent)) return;
    ElMessage.warning(t("studentPeerReview.submit.unknown"));
  } finally {
    if (isCurrent()) submitting.value = false;
  }
};

const recoverReview = async (snapshot, current) => {
  try {
    const latestResponse = await http.get("/api/peer-review/my-tasks", {
      silentHttpError: true,
    });
    if (!current()) return false;
    if (
      latestResponse.data?.code !== 0 ||
      !Array.isArray(latestResponse.data?.data)
    )
      return false;
    const latest = latestResponse.data.data.find(
      (task) =>
        String(task.taskId) === snapshot.taskId &&
        String(task.submissionId) === snapshot.submissionId,
    );
    assignment.value = latest || null;
    if (latest?.submitted) {
      resultUnknown.value = false;
      reviewForm.value = { score: latest.score, comment: latest.comment || "" };
      initialReview = JSON.stringify(reviewForm.value);
      ElMessage.success(t("studentPeerReview.submit.success"));
      return true;
    }
    return false;
  } catch {
    return false;
  }
};
const checkReviewResult = async () => {
  if (submitting.value) return;
  const revision = fetchRequestId;
  submitting.value = true;
  try {
    await recoverReview(
      {
        taskId: String(route.params.id),
        submissionId: String(route.query.submissionId),
      },
      () => revision === fetchRequestId,
    );
  } finally {
    if (revision === fetchRequestId) submitting.value = false;
  }
};
const hasDraft = () =>
  Boolean(
    assignment.value &&
      !assignment.value.submitted &&
      reviewForm.value.comment.trim() &&
      JSON.stringify(reviewForm.value) !== initialReview,
  );
const allowLeave = async () => {
  if (confirming.value || submitting.value || !hasDraft()) return true;
  const revision = fetchRequestId;
  try {
    await ElMessageBox.confirm(
      t("studentPeerReview.submit.discardDraft"),
      t("studentPeerReview.submit.confirmTitle"),
      { type: "warning", customClass: "student-peer-confirm" },
    );
    return revision === fetchRequestId;
  } catch {
    return false;
  }
};
onBeforeRouteLeave(allowLeave);
onBeforeRouteUpdate((to, from) =>
  to.params.id === from.params.id &&
  to.query.submissionId === from.query.submissionId
    ? true
    : allowLeave(),
);

const goBack = () => {
  router.push({ name: "StudentPeerReviews" });
};

const formatDateTime = (dateStr) => {
  if (!dateStr) return "-";
  const date = new Date(dateStr);
  return date.toLocaleString("zh-CN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  });
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.isAuthenticated,
  ],
  fetchAssignment,
  { flush: "sync" },
);

onMounted(fetchAssignment);
</script>

<style scoped>
.peer-review-submit-page {
  font-size: 1rem;
  overflow-wrap: anywhere;
  --el-font-size-base: 0.875rem;
  --el-font-size-large: 1.125rem;
  padding: 20px;
  max-width: 1200px;
  margin: 0 auto;
  font-family: var(
    --font-body,
    "MiSans",
    "HarmonyOS Sans SC",
    "Microsoft YaHei",
    sans-serif
  );
  box-sizing: border-box;
  overflow-x: clip;
}

.el-page-header {
  margin-bottom: 24px;
}

.peer-review-submit-page :deep(.el-page-header__title),
.peer-review-submit-page :deep(.el-form-item__label) {
  font-size: 0.875rem;
  height: auto;
  line-height: 1.5;
}

.peer-review-submit-page :deep(.el-page-header__content) {
  font-size: 1.125rem;
}

.peer-review-submit-page :deep(.el-textarea__inner) {
  font-size: 0.875rem;
  line-height: 1.6;
}

.peer-review-submit-page :deep(.el-input__count) {
  font-size: 0.75rem;
  line-height: 1.5;
}

.peer-review-submit-page :deep(.el-button),
.peer-review-submit-page :deep(button.el-button.el-button--large) {
  font-size: 0.9375rem !important;
  height: auto;
  min-height: 44px;
  line-height: 1.4 !important;
  white-space: normal;
  padding-block: 8px;
}

.review-form :deep(.el-form-item__content) {
  line-height: 1.6;
  gap: 8px;
}

.loading-card {
  margin-top: 20px;
}

.content-container {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-width: 0;
}

.card-header {
  font-family: var(--font-serif);
  font-size: 1.125rem;
  font-weight: 600;
  color: var(--text-primary);
  text-wrap: balance;
}

.assignment-info {
  margin-top: 20px;
}

.info-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 300px), 1fr));
  gap: 16px;
}

.info-item {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 4px 8px;
  font-size: 0.875rem;
}

.info-item .label {
  color: var(--text-tertiary);
  min-width: 80px;
  flex: 0 0 auto;
}

.info-item .value {
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}

.assignment-content {
  margin-top: 20px;
}

.content-text {
  font-size: 0.9375rem;
  line-height: 1.8;
  color: var(--text-primary);
  padding: 16px;
  background: var(--surface-2);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  white-space: pre-wrap;
  word-break: break-word;
}

.rubric-panel {
  margin-top: 20px;
  padding-top: 20px;
  border-top: 1px solid var(--border-subtle);
}

.rubric-panel h4 {
  margin: 0 0 12px 0;
  font-size: 0.875rem;
  font-weight: 600;
  color: var(--text-primary);
  text-wrap: balance;
}

.rubric-panel p {
  margin: 0;
  color: var(--text-secondary);
  line-height: 1.7;
}

.review-form {
  margin-top: 20px;
  min-width: 0;
}

.assignment-info :deep(.el-card__header),
.assignment-info :deep(.ep-card__header),
.assignment-info :deep(.el-card__body),
.assignment-info :deep(.ep-card__body),
.assignment-content :deep(.el-card__header),
.assignment-content :deep(.ep-card__header),
.assignment-content :deep(.el-card__body),
.assignment-content :deep(.ep-card__body),
.review-form :deep(.el-card__header),
.review-form :deep(.ep-card__header),
.review-form :deep(.el-card__body),
.review-form :deep(.ep-card__body) {
  min-width: 0;
}

.score-control {
  display: grid;
  gap: 12px;
}

.score-control__header {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: baseline;
  gap: 8px 12px;
}

.score-control__output {
  font-family: var(--font-serif);
  font-variant-numeric: tabular-nums;
  font-size: 1.875rem;
  font-weight: 600;
  color: var(--color-primary);
}

.score-control__limit {
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
  font-size: 0.8125rem;
}

.score-control__range {
  width: 100%;
  min-height: 44px;
  accent-color: var(--color-primary);
}

.score-control__range:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 3px;
}

.score-control__hint {
  margin: 0;
  color: var(--text-tertiary);
  font-size: 0.75rem;
  line-height: 1.5;
}

.quick-score-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
  gap: 12px;
}

.quick-score-btn {
  min-height: 44px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 12px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-1);
  color: var(--text-primary);
  font: inherit;
  cursor: pointer;
  transition:
    border-color var(--transition-fast),
    background-color var(--transition-fast),
    color var(--transition-fast),
    box-shadow var(--transition-fast);
}

.quick-score-btn:hover {
  border-color: var(--color-primary);
  background: var(--color-primary-soft);
}

.quick-score-btn:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}

.quick-score-btn.is-active {
  border-color: var(--color-primary);
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 600;
}

.quick-score-btn__label,
.quick-score-btn__value {
  font-size: 0.875rem;
  line-height: 1.4;
  text-wrap: balance;
}

.quick-score-btn__value {
  flex: 0 0 auto;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.peer-empty {
  display: grid;
  justify-items: center;
  gap: 10px;
  min-height: 220px;
  padding: 44px 16px;
  color: var(--text-secondary);
  text-align: center;
}

.peer-empty__icon {
  width: 44px;
  height: 44px;
  padding: 10px;
  color: var(--color-primary);
  background: var(--surface-2);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
}

.peer-empty p {
  margin: 0;
  font-size: 0.875rem;
  line-height: 1.6;
}

.peer-state {
  display: flex;
  min-height: 48px;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding: 12px 16px;
  border-radius: var(--radius-md);
  border-color: var(--color-primary);
  background: var(--surface-2);
  color: var(--text-secondary);
  line-height: 1.6;
}

.peer-state--error {
  border-inline-start-color: var(--color-seal);
  color: var(--color-seal);
}

.peer-state--closed {
  border-inline-start-color: var(--color-warning);
}

.peer-state--submitted {
  border-inline-start-color: var(--color-success);
}

.review-form :deep(.el-button) {
  min-height: 44px;
}

.review-form :deep(.el-form-item__content),
.review-form :deep(.ep-form-item__content) {
  width: 100%;
  max-width: 100%;
  align-items: stretch;
}

.review-form :deep(.el-input),
.review-form :deep(.ep-input),
.review-form :deep(.el-textarea),
.review-form :deep(.ep-textarea) {
  display: block;
  width: 100%;
  max-width: 100%;
  box-sizing: border-box;
}

.review-form :deep(.el-input__wrapper),
.review-form :deep(.ep-input__wrapper),
.review-form :deep(.el-textarea__inner),
.review-form :deep(.ep-textarea__inner) {
  width: 100%;
  max-width: 100%;
  box-sizing: border-box;
}

.review-form :deep(.el-textarea__inner),
.review-form :deep(.ep-textarea__inner) {
  min-height: 180px;
  resize: vertical;
  line-height: 1.7;
}

@media (max-width: 768px) {
  .peer-review-submit-page {
    padding: 16px;
  }

  .info-grid {
    grid-template-columns: 1fr;
  }

  .score-control__header {
    display: grid;
    grid-template-columns: 1fr;
  }
}

@media (max-width: 560px) {
  .peer-review-submit-page {
    padding: 12px;
  }

  .el-page-header {
    margin-bottom: 16px;
  }

  .quick-score-grid {
    grid-template-columns: 1fr;
  }

  .quick-score-btn {
    justify-content: flex-start;
  }

  .review-form :deep(.el-form-item:last-child .el-form-item__content),
  .review-form :deep(.ep-form-item:last-child .ep-form-item__content) {
    display: grid;
    grid-template-columns: 1fr;
  }

  .review-form :deep(.el-form-item:last-child .el-button),
  .review-form :deep(.ep-form-item:last-child .ep-button) {
    width: 100%;
    margin-left: 0;
  }
}
</style>

<style>
.student-peer-confirm {
  --el-font-size-base: 0.875rem;
  font-size: 1rem;
  overflow-wrap: anywhere;
}

.student-peer-confirm .el-message-box__title {
  line-height: 1.4;
}

.student-peer-confirm .el-message-box__message p {
  font-size: 0.875rem;
  line-height: 1.6;
}

.student-peer-confirm .el-message-box__btns {
  flex-wrap: wrap;
  gap: 8px;
}

.student-peer-confirm .el-button {
  font-size: 0.875rem;
  height: auto;
  min-height: 44px;
  line-height: 1.4;
  white-space: normal;
  padding-block: 8px;
}
</style>
