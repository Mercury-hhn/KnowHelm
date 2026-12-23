<template>
  <div class="teach-quiz-detail-page">
    <section class="hero-panel">
      <div class="hero-copy">
        <span class="hero-kicker">{{
          t("teachQuizDetailPage.hero.kicker")
        }}</span>
        <h1 class="hero-title">
          {{
            quiz?.title ||
            t(
              loadError
                ? "teachQuizDetailPage.messages.loadFailed"
                : "teachQuizDetailPage.states.loading",
            )
          }}
        </h1>
        <p class="hero-subtitle">
          <span class="badge" :class="statusClass(quiz?.status)">{{
            statusLabel(quiz?.status)
          }}</span>
          ·
          {{
            t("teachQuizDetailPage.hero.meta", {
              count: quiz ? questions.length : "—",
              duration: quiz?.durationMinutes ?? "—",
            })
          }}
        </p>
      </div>
      <div class="hero-actions">
        <button type="button" class="ghost-btn" @click="goBack">
          {{ t("teachQuizDetailPage.actions.back") }}
        </button>
        <button
          v-if="quiz?.status === 'DRAFT'"
          type="button"
          class="primary-btn"
          :disabled="publishing"
          @click="publishQuiz"
        >
          {{ t("teachQuizDetailPage.actions.publish") }}
        </button>
      </div>
    </section>

    <div v-if="loadError" class="state-tip" role="alert">
      <p>{{ loadError }}</p>
      <button
        type="button"
        class="ghost-btn"
        :disabled="loading"
        @click="loadQuiz"
      >
        {{ t("teachQuizDetailPage.actions.retry") }}
      </button>
    </div>

    <section
      v-if="quiz?.status === 'PUBLISHED' || quiz?.status === 'CLOSED'"
      class="results-section"
    >
      <div class="panel-head">
        <h2>{{ t("teachQuizDetailPage.results.title") }}</h2>
        <button
          type="button"
          class="ghost-btn"
          :disabled="loadingResults"
          @click="loadResults"
        >
          {{ t("teachQuizDetailPage.actions.refresh") }}
        </button>
      </div>
      <div v-if="loadingResults" class="state-tip">
        {{ t("teachQuizDetailPage.states.loading") }}
      </div>
      <div v-else-if="resultsError" class="state-tip" role="alert">
        {{ resultsError }}
      </div>
      <div v-else-if="results.length === 0" class="state-tip">
        {{ t("teachQuizDetailPage.results.empty") }}
      </div>
      <div v-else class="table-shell">
        <el-table :data="results" class="results-table">
          <el-table-column
            :label="t('teachQuizDetailPage.results.studentId')"
            min-width="140"
          >
            <template #default="{ row }">{{
              t("teachQuizDetailPage.results.studentValue", { id: row.userId })
            }}</template>
          </el-table-column>
          <el-table-column
            :label="t('teachQuizDetailPage.results.score')"
            min-width="120"
          >
            <template #default="{ row }">{{ row.score ?? "-" }}</template>
          </el-table-column>
          <el-table-column
            :label="t('teachQuizDetailPage.results.status')"
            min-width="120"
          >
            <template #default="{ row }">{{
              resultStatus(row.status)
            }}</template>
          </el-table-column>
          <el-table-column
            :label="t('teachQuizDetailPage.results.actions')"
            min-width="120"
          >
            <template #default="{ row }">
              <button
                v-if="row.status === 'PENDING_REVIEW'"
                type="button"
                class="ghost-btn"
                :disabled="gradingAttemptId !== null"
                @click="gradeResult(row)"
              >
                {{ t("teachQuizDetailPage.results.grade") }}
              </button>
            </template>
          </el-table-column>
          <el-table-column
            :label="t('teachQuizDetailPage.results.submittedAt')"
            min-width="180"
          >
            <template #default="{ row }">{{
              formatDate(row.submittedAt)
            }}</template>
          </el-table-column>
        </el-table>
      </div>
    </section>

    <section v-if="!loadError" class="questions-section">
      <div class="panel-head">
        <h2>
          {{
            t("teachQuizDetailPage.questions.title", {
              count: quiz ? questions.length : "—",
            })
          }}
        </h2>
      </div>
      <div v-if="loading" class="state-tip">
        {{ t("teachQuizDetailPage.states.loading") }}
      </div>
      <div v-else-if="questions.length === 0" class="state-tip">
        {{ t("teachQuizDetailPage.questions.empty") }}
      </div>
      <div v-else class="question-list">
        <div v-for="(q, idx) in questions" :key="q.id" class="question-card">
          <div class="q-header">
            <span class="q-num">{{
              t("teachQuizDetailPage.questions.questionNo", { index: idx + 1 })
            }}</span>
            <span class="q-type">{{ typeLabel(q.type) }}</span>
            <span class="q-score">{{
              q.score != null
                ? t("teachQuizDetailPage.questions.scoreValue", {
                    score: q.score,
                  })
                : "—"
            }}</span>
          </div>
          <p class="q-content">{{ q.content }}</p>
          <div
            v-if="q.type !== 'SHORT' && parseJson(q.options)"
            class="q-options"
          >
            <div
              v-for="(opt, oi) in parseJson(q.options)"
              :key="oi"
              class="q-option"
            >
              <span class="opt-label">{{ String.fromCharCode(65 + oi) }}.</span>
              {{ opt }}
            </div>
          </div>
          <div class="q-answer">
            <span>{{ t("teachQuizDetailPage.questions.correctAnswer") }}</span>
            <strong>{{ formatAnswer(q.type, q.answer) }}</strong>
          </div>
        </div>
      </div>
    </section>
    <el-dialog
      v-model="gradeDialogVisible"
      :title="t('teachQuizDetailPage.results.grade')"
      width="min(720px, 92vw)"
      :close-on-click-modal="!submittingGrade"
      :close-on-press-escape="!submittingGrade"
      :show-close="!submittingGrade"
      class="quiz-grade-dialog"
      @closed="resetGradeDialog"
    >
      <div v-if="gradingRow" class="grade-dialog-body">
        <div class="grade-summary-bar">
          <span>
            {{
              t("teachQuizDetailPage.results.studentValue", {
                id: gradingRow.userId,
              })
            }}
          </span>
          <span>客观题得分：{{ objectiveBaseScore }}</span>
          <strong class="grade-summary-total">
            本次总分：{{ computedGradeTotal }} / {{ quizMaxScore }}
          </strong>
        </div>

        <div class="grade-question-list">
          <article
            v-for="(question, index) in questions"
            :key="question.id"
            class="grade-question-card"
          >
            <div class="grade-question-head">
              <strong>
                {{
                  t("teachQuizDetailPage.messages.reviewQuestion", {
                    index: index + 1,
                    id: question.id,
                    score: question.score,
                  })
                }}
              </strong>
              <span class="q-type">{{ typeLabel(question.type) }}</span>
            </div>
            <p class="grade-question-content">{{ question.content }}</p>
            <p v-if="question.answer" class="grade-question-ref">
              <span>{{ t("teachQuizDetailPage.questions.correctAnswer") }}</span>
              <strong>{{ formatAnswer(question.type, question.answer) }}</strong>
            </p>
            <p class="grade-question-answer">
              {{
                t("teachQuizDetailPage.messages.studentAnswer", {
                  answer: formatStudentAnswer(question.id),
                })
              }}
            </p>
            <div v-if="question.type === 'SHORT'" class="grade-score-row">
              <label :for="`grade-short-${question.id}`">
                本题得分（0 ~ {{ Number(question.score || 0) }} 分）
              </label>
              <input
                :id="`grade-short-${question.id}`"
                v-model="gradeShortScores[String(question.id)]"
                type="number"
                class="grade-score-input"
                min="0"
                :max="Number(question.score || 0)"
                step="1"
                :disabled="submittingGrade"
                :data-question-id="question.id"
              />
            </div>
          </article>
        </div>

        <div v-if="shortQuestionsList.length === 0" class="grade-score-row">
          <label for="grade-manual-total">最终总分（0 ~ {{ quizMaxScore }} 分）</label>
          <input
            id="grade-manual-total"
            v-model="gradeManualScore"
            type="number"
            class="grade-score-input"
            min="0"
            :max="quizMaxScore"
            step="1"
            :disabled="submittingGrade"
          />
        </div>

        <div class="grade-feedback-box">
          <label for="grade-feedback-input">
            {{ t("teachQuizDetailPage.messages.feedbackLabel") }}
          </label>
          <textarea
            id="grade-feedback-input"
            v-model="gradeFeedback"
            class="quiz-review-feedback"
            :aria-label="t('teachQuizDetailPage.messages.feedbackLabel')"
            maxlength="1000"
            rows="3"
            :disabled="submittingGrade"
          />
        </div>

        <p v-if="gradeValidationError" class="grade-error-tip" role="alert">
          {{ gradeValidationError }}
        </p>
      </div>
      <template #footer>
        <div class="grade-dialog-footer">
          <button
            type="button"
            class="ghost-btn"
            :disabled="submittingGrade"
            @click="closeGradeDialog"
          >
            {{ t("common.cancel") }}
          </button>
          <button
            type="button"
            class="primary-btn"
            :disabled="submittingGrade || Boolean(gradeValidationError)"
            @click="submitGradeDialog"
          >
            {{ submittingGrade ? "提交中..." : t("teachQuizDetailPage.results.grade") }}
          </button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onUnmounted, computed, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useRoute, useRouter } from "vue-router";
import dayjs from "dayjs";
import http from "@/api/http";
import notify, { confirmAction } from "@/utils/notify";
import { useAuthStore } from "@/store/auth";

const route = useRoute();
const router = useRouter();
const { t } = useI18n();
const auth = useAuthStore();
const quizId = computed(() => Number(route.params.id));

const quiz = ref(null);
const questions = ref([]);
const results = ref([]);
const loading = ref(false);
const loadingResults = ref(false);
const gradingAttemptId = ref(null);
const gradeDialogVisible = ref(false);
const gradingRow = ref(null);
const gradingAnswers = ref({});
const gradeShortScores = reactive({});
const gradeManualScore = ref("0");
const gradeFeedback = ref("");
const submittingGrade = ref(false);
const publishing = ref(false);
const loadError = ref("");
const resultsError = ref("");
let pageEpoch = 0;
let disposed = false;
let resultsRequestId = 0;
let quizRequestId = 0;
watch(
  [
    quizId,
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.profile?.role,
    () => auth.isAuthenticated,
  ],
  () => {
    pageEpoch += 1;
    gradingAttemptId.value = null;
    gradeDialogVisible.value = false;
    gradingRow.value = null;
    submittingGrade.value = false;
    publishing.value = false;
    loadError.value = "";
    resultsError.value = "";
    quiz.value = null;
    questions.value = [];
    results.value = [];
    loadingResults.value = false;
    loading.value = false;
    if (auth.isAuthenticated) void loadQuiz();
  },
  { flush: "sync" },
);
onUnmounted(() => {
  disposed = true;
});

const formatDate = (v) => (v ? dayjs(v).format("YYYY-MM-DD HH:mm") : "-");
const statusLabel = (s) =>
  ({
    DRAFT: t("teachQuizDetailPage.status.draft"),
    PUBLISHED: t("teachQuizDetailPage.status.published"),
    CLOSED: t("teachQuizDetailPage.status.closed"),
  })[s] || s;
const statusClass = (s) =>
  ({ DRAFT: "badge-gray", PUBLISHED: "badge-green", CLOSED: "badge-red" })[s] ||
  "";
const resultStatus = (s) =>
  ({
    SUBMITTED: t("teachQuizDetailPage.results.submitted"),
    PENDING_REVIEW: t("teachQuizDetailPage.results.pendingReview"),
  })[s] ||
  s ||
  "-";
const typeLabel = (type) =>
  ({
    SINGLE: t("teachQuizDetailPage.types.single"),
    SINGLE_CHOICE: t("teachQuizDetailPage.types.single"),
    MULTI: t("teachQuizDetailPage.types.multi"),
    MULTI_CHOICE: t("teachQuizDetailPage.types.multi"),
    SHORT: t("teachQuizDetailPage.types.short"),
    SHORT_ANSWER: t("teachQuizDetailPage.types.short"),
  })[type] || type;

const parseJson = (str) => {
  try {
    return JSON.parse(str);
  } catch {
    return null;
  }
};
const formatAnswer = (type, ans) => {
  if (!ans) return "-";
  try {
    const v = JSON.parse(ans);
    return Array.isArray(v) ? v.join(", ") : String(v);
  } catch {
    return ans;
  }
};

const loadQuiz = async () => {
  if (disposed) return;
  const epoch = pageEpoch;
  const requestId = ++quizRequestId;
  const targetId = quizId.value;
  const isCurrent = () =>
    !disposed && epoch === pageEpoch && requestId === quizRequestId;
  loading.value = true;
  loadError.value = "";
  try {
    const { data } = await http.get(`/api/quizzes/${targetId}`, {
      silentHttpError: true,
    });
    if (!isCurrent()) return;
    quiz.value = data?.data?.quiz;
    questions.value = Array.isArray(data?.data?.questions)
      ? data.data.questions
      : [];
    if (quiz.value?.status === "PUBLISHED" || quiz.value?.status === "CLOSED") {
      await loadResults();
    }
  } catch (e) {
    if (!isCurrent()) return;
    quiz.value = null;
    questions.value = [];
    results.value = [];
    resultsRequestId += 1;
    loadingResults.value = false;
    loadError.value =
      e?.response?.data?.msg || t("teachQuizDetailPage.messages.loadFailed");
  } finally {
    if (isCurrent()) loading.value = false;
  }
};
onMounted(() => {
  if (auth.isAuthenticated) void loadQuiz();
});

const loadResults = async () => {
  if (disposed) return;
  const epoch = pageEpoch;
  const requestId = ++resultsRequestId;
  const isCurrent = () =>
    !disposed && epoch === pageEpoch && requestId === resultsRequestId;
  loadingResults.value = true;
  resultsError.value = "";
  try {
    const { data } = await http.get(`/api/quizzes/${quizId.value}/results`, {
      silentHttpError: true,
    });
    if (!isCurrent()) return;
    results.value = Array.isArray(data?.data) ? data.data : [];
  } catch (e) {
    if (!isCurrent()) return;
    results.value = [];
    resultsError.value =
      e?.response?.data?.msg || t("teachQuizDetailPage.messages.resultsFailed");
  } finally {
    if (isCurrent()) loadingResults.value = false;
  }
};

const goBack = () => {
  if (typeof window !== "undefined" && window.history.length > 1) {
    router.back();
  } else {
    router.push("/teach/quiz");
  }
};

const shortQuestionsList = computed(() =>
  questions.value.filter((question) => question.type === "SHORT"),
);

const quizMaxScore = computed(() =>
  questions.value.reduce(
    (total, question) => total + Number(question.score || 0),
    0,
  ),
);

const objectiveBaseScore = computed(() => Number(gradingRow.value?.score || 0));

const parseValidNonNegativeInt = (raw, maxAllowed) => {
  const text = String(raw ?? "").trim();
  if (!/^[0-9]+$/.test(text)) return null;
  const num = Number(text);
  if (!Number.isSafeInteger(num) || num < 0 || num > maxAllowed) return null;
  return num;
};

const gradeValidationError = computed(() => {
  if (!gradingRow.value) return "";
  if (shortQuestionsList.value.length === 0) {
    const manual = parseValidNonNegativeInt(
      gradeManualScore.value,
      quizMaxScore.value,
    );
    return manual === null
      ? t("teachQuizDetailPage.messages.gradeInvalid", {
          max: quizMaxScore.value,
        })
      : "";
  }
  for (const question of shortQuestionsList.value) {
    const maxQ = Number(question.score || 0);
    const parsed = parseValidNonNegativeInt(
      gradeShortScores[String(question.id)],
      maxQ,
    );
    if (parsed === null) {
      return t("teachQuizDetailPage.messages.questionScoresInvalid");
    }
  }
  if (computedGradeTotal.value > quizMaxScore.value) {
    return t("teachQuizDetailPage.messages.gradeInvalid", {
      max: quizMaxScore.value,
    });
  }
  return "";
});

const computedGradeTotal = computed(() => {
  if (!gradingRow.value) return 0;
  if (shortQuestionsList.value.length === 0) {
    const manual = Number(gradeManualScore.value);
    return Number.isFinite(manual) ? manual : 0;
  }
  const shortSum = shortQuestionsList.value.reduce((sum, question) => {
    const val = Number(gradeShortScores[String(question.id)]);
    return sum + (Number.isFinite(val) ? val : 0);
  }, 0);
  return objectiveBaseScore.value + shortSum;
});

const formatStudentAnswer = (questionId) => {
  const answer = gradingAnswers.value?.[String(questionId)];
  if (answer == null || answer === "") {
    return t("teachQuizDetailPage.messages.unanswered");
  }
  return Array.isArray(answer) ? answer.join(", ") : String(answer);
};

const resetGradeDialog = () => {
  gradingRow.value = null;
  gradingAnswers.value = {};
  gradeFeedback.value = "";
  gradeManualScore.value = "0";
  Object.keys(gradeShortScores).forEach((key) => {
    delete gradeShortScores[key];
  });
  gradingAttemptId.value = null;
  submittingGrade.value = false;
};

const closeGradeDialog = () => {
  if (submittingGrade.value) return;
  gradeDialogVisible.value = false;
  resetGradeDialog();
};

const gradeResult = (row) => {
  if (
    disposed ||
    gradingAttemptId.value !== null ||
    row.status !== "PENDING_REVIEW"
  ) {
    return;
  }
  gradingAttemptId.value = row.attemptId;
  gradingRow.value = row;
  const parsedAnswers =
    typeof row.answers === "string" ? parseJson(row.answers) : row.answers;
  gradingAnswers.value =
    parsedAnswers && typeof parsedAnswers === "object" ? parsedAnswers : {};
  Object.keys(gradeShortScores).forEach((key) => {
    delete gradeShortScores[key];
  });
  for (const question of shortQuestionsList.value) {
    gradeShortScores[String(question.id)] = "0";
  }
  gradeManualScore.value = String(row.score ?? 0);
  gradeFeedback.value = "";
  gradeDialogVisible.value = true;
};

const submitGradeDialog = async () => {
  if (
    disposed ||
    submittingGrade.value ||
    !gradingRow.value ||
    gradeValidationError.value
  ) {
    return;
  }
  const epoch = pageEpoch;
  const attemptId = gradingRow.value.attemptId;
  const isCurrent = () => !disposed && epoch === pageEpoch;
  const questionScores =
    shortQuestionsList.value.length > 0
      ? Object.fromEntries(
          shortQuestionsList.value.map((question) => [
            String(question.id),
            Number(gradeShortScores[String(question.id)]),
          ]),
        )
      : undefined;
  const score = computedGradeTotal.value;
  const feedback = gradeFeedback.value.trim();

  submittingGrade.value = true;
  let submitted = false;
  try {
    submitted = true;
    await http.put(
      `/api/quizzes/attempts/${attemptId}/grade`,
      {
        score,
        ...(questionScores ? { questionScores } : {}),
        ...(feedback ? { feedback } : {}),
      },
      { silentHttpError: true },
    );
    if (!isCurrent()) return;
    notify.success(t("teachQuizDetailPage.messages.graded"));
    gradeDialogVisible.value = false;
    resetGradeDialog();
    await loadResults();
  } catch (e) {
    if (isCurrent()) {
      notify.error(
        e?.response?.data?.msg ||
          e?.message ||
          t("teachQuizDetailPage.messages.gradeFailed"),
      );
      if (submitted) await loadResults();
    }
  } finally {
    if (isCurrent()) {
      submittingGrade.value = false;
    }
  }
};

const publishQuiz = async () => {
  if (
    disposed ||
    publishing.value ||
    loading.value ||
    quiz.value?.status !== "DRAFT"
  )
    return;
  const epoch = pageEpoch;
  const targetId = quizId.value;
  const isCurrent = () =>
    !disposed && epoch === pageEpoch && targetId === quizId.value;
  publishing.value = true;
  let submitted = false;
  try {
    if (
      !(await confirmAction(
        t("teachQuizDetailPage.messages.publishConfirm"),
      )) ||
      !isCurrent()
    )
      return;
    submitted = true;
    await http.post(`/api/quizzes/${targetId}/publish`, undefined, {
      silentHttpError: true,
    });
    if (!isCurrent()) return;
    notify.success(t("teachQuizDetailPage.messages.published"));
    await loadQuiz();
  } catch (e) {
    if (!isCurrent()) return;
    notify.error(
      e?.response?.data?.msg || t("teachQuizDetailPage.messages.publishFailed"),
    );
    if (submitted) await loadQuiz();
  } finally {
    if (isCurrent()) publishing.value = false;
  }
};
</script>

<style scoped>
.teach-quiz-detail-page {
  min-height: 100dvh;
  padding: 24px;
  background: var(--color-bg-base, #f5f7fa);
  font-size: 1rem;
  overflow-wrap: anywhere;
  --el-font-size-base: 0.875rem;
}

.hero-panel {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: flex-end;
  gap: 20px;
  padding: 28px;
  border-radius: var(--radius-card);
  margin-bottom: 20px;
  background: var(--surface-2);
  box-shadow: 0 28px 52px rgba(15, 23, 42, 0.22);
}

.hero-kicker {
  display: inline-flex;
  margin-bottom: 10px;
  font-size: 0.75rem;
  font-weight: 700;
  letter-spacing: 0.14em;
  text-transform: uppercase;
  color: rgba(255, 255, 255, 0.76);
}
.hero-copy {
  min-width: 0;
  max-width: 100%;
}
.hero-title {
  margin: 0;
  font-size: 1.75rem;
  color: var(--text-primary);
  text-wrap: balance;
  overflow-wrap: anywhere;
}
.hero-subtitle {
  margin: 8px 0 0;
  color: var(--text-secondary);
  font-size: 0.875rem;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}
.hero-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  min-width: 0;
}

.ghost-btn,
.primary-btn {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 0 16px;
  border-radius: 14px;
  font-size: 0.875rem;
  font-weight: 600;
  cursor: pointer;
}
.ghost-btn {
  border: 1px solid var(--border-default);
  background: var(--surface-2);
  color: var(--text-primary);
}
.primary-btn {
  border: 1px solid var(--color-primary);
  background: var(--color-primary);
  color: var(--text-inverse);
}

.badge {
  display: inline-flex;
  padding: 4px 12px;
  border-radius: var(--radius-sm);
  font-size: 0.75rem;
  font-weight: 600;
}
.badge-gray {
  background: var(--surface-2);
  color: var(--text-secondary);
}
.badge-green {
  background: rgba(var(--color-success-rgb), 0.12);
  color: var(--color-success);
}
.badge-red {
  background: rgba(var(--color-danger-rgb), 0.12);
  color: var(--color-seal);
}

.results-section,
.questions-section {
  padding: 20px 24px;
  border-radius: var(--radius-card);
  background: var(--surface-1);
  border: 1px solid var(--border-default);
  box-shadow: var(--shadow-1);
  margin-bottom: 16px;
}

.hero-panel,
.results-section,
.questions-section {
  min-width: 0;
  max-width: 100%;
}

.panel-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}
.panel-head h2 {
  margin: 0;
  font-size: 1.125rem;
  color: var(--color-text-primary, #0f172a);
}

.table-shell {
  width: 100%;
  max-width: 100%;
  min-width: 0;
  overflow-x: auto;
  scrollbar-gutter: stable both-edges;
}

.results-table {
  width: 100%;
  min-width: 520px;
}

.results-table :deep(.cell) {
  font-size: 0.875rem;
  line-height: 1.5;
}

.question-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.question-card {
  padding: 16px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-2);
}
.q-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}
.q-num {
  font-size: 0.75rem;
  font-weight: 700;
  color: var(--text-secondary);
}
.q-type {
  font-size: 0.75rem;
  padding: 4px 8px;
  border-radius: 6px;
  background: rgba(59, 130, 246, 0.1);
  color: var(--primary);
  font-weight: 700;
}
.q-score {
  font-size: 0.75rem;
  color: var(--text-secondary);
  margin-left: auto;
}
.q-content {
  margin: 0 0 10px;
  color: var(--color-text-primary, #0f172a);
  font-size: 0.875rem;
  line-height: 1.6;
}
.q-options {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 10px;
}
.q-option {
  display: flex;
  gap: 8px;
  font-size: 0.8125rem;
  color: var(--color-text-secondary, #334155);
}
.opt-label {
  font-weight: 600;
  min-width: 18px;
}
.q-answer {
  font-size: 0.8125rem;
  color: var(--text-secondary);
}
.q-answer strong {
  color: #15803d;
  margin-left: 4px;
}
.state-tip {
  padding: 24px;
  color: var(--color-text-muted, #64748b);
  text-align: center;
}

/* ——— Dark mode ——— */
[data-theme="dark"] .teach-quiz-detail-page {
  background: var(--color-bg-base, #0f172a);
}
[data-theme="dark"] .results-section,
[data-theme="dark"] .questions-section {
  background: var(--color-bg-surface, #1e293b);
  border-color: rgba(148, 163, 184, 0.12);
}
[data-theme="dark"] .question-card {
  background: rgba(15, 23, 42, 0.7);
  border-color: rgba(148, 163, 184, 0.12);
}
[data-theme="dark"] .ghost-btn {
  background: rgba(30, 41, 59, 0.9);
  color: #f1f5f9;
  border-color: rgba(148, 163, 184, 0.18);
}
[data-theme="dark"] .q-answer strong {
  color: #4ade80;
}

/* ——— Mobile responsive ——— */
@media (max-width: 768px) {
  .teach-quiz-detail-page {
    padding: 16px;
  }
  .hero-panel {
    flex-direction: column;
    align-items: stretch;
  }
  .hero-actions {
    flex-direction: column;
    align-items: stretch;
  }
  .hero-actions .ghost-btn,
  .hero-actions .primary-btn {
    width: 100%;
  }
  .panel-head {
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
  }
}

.teach-quiz-detail-page .hero-panel,
.teach-quiz-detail-page .questions-section,
.teach-quiz-detail-page .results-section,
.teach-quiz-detail-page .question-card {
  background: var(--surface-1);
  color: var(--text-primary);
  border-color: var(--border-light);
}

.teach-quiz-detail-page .ghost-btn,
.teach-quiz-detail-page .row-action,
.teach-quiz-detail-page .header-btn,
.teach-quiz-detail-page .tab {
  background: var(--surface-2);
  color: var(--text-primary);
  border-color: var(--border-medium);
}
.teach-quiz-detail-page .hero-kicker,
.teach-quiz-detail-page .panel-kicker,
.teach-quiz-detail-page .page-kicker,
.teach-quiz-detail-page .filter-kicker {
  color: var(--primary);
}
.teach-quiz-detail-page .primary-btn {
  background: var(--primary);
  color: var(--text-inverse);
}

.grade-dialog-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-height: 62vh;
  overflow-y: auto;
  padding-right: 4px;
}

.grade-summary-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  border-radius: 10px;
  background: var(--surface-2, #f8fafc);
  border: 1px solid var(--border-medium, #dce3ed);
  font-size: 0.9rem;
}

.grade-summary-total {
  color: var(--primary, #1c5a8f);
}

.grade-question-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.grade-question-card {
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--border-medium, #dce3ed);
  background: var(--surface-1, #fff);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.grade-question-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.grade-question-content,
.grade-question-ref,
.grade-question-answer {
  margin: 0;
  line-height: 1.55;
  font-size: 0.9rem;
  overflow-wrap: anywhere;
}

.grade-score-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 6px;
  padding-top: 8px;
  border-top: 1px dashed var(--border-medium, #dce3ed);
}

.grade-score-input {
  width: 110px;
  height: 36px;
  padding: 0 10px;
  border-radius: 8px;
  border: 1px solid var(--border-medium, #cbd5e1);
  background: var(--surface-1, #fff);
  color: var(--text-primary, #0f172a);
  font-size: 0.95rem;
}

.grade-feedback-box {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.quiz-review-feedback {
  width: 100%;
  box-sizing: border-box;
  padding: 10px;
  border: 1px solid var(--border-medium, #dce3ed);
  border-radius: 8px;
  font: inherit;
  color: var(--text-primary, #0f172a);
  background: var(--surface-1, #fff);
}

.grade-error-tip {
  margin: 0;
  color: #dc2626;
  font-size: 0.875rem;
}

.grade-dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>

<style>
.quiz-review-prompt {
  --el-font-size-base: 0.875rem;
  --el-font-size-small: 0.8125rem;
  font-size: 1rem;
  overflow-wrap: anywhere;
}

.quiz-review-prompt .el-message-box__message,
.quiz-review-prompt .el-textarea__inner,
.quiz-review-prompt .el-button {
  font-size: 0.875rem;
}

.quiz-review-prompt .el-message-box__title {
  line-height: 1.3;
}

.quiz-review-prompt .el-message-box__message p {
  line-height: 1.6;
}

.quiz-review-prompt .el-button {
  height: auto;
  min-height: 2.5rem;
  white-space: normal;
}
</style>
