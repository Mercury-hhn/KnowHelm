import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useRoute, useRouter } from "vue-router";
import dayjs from "dayjs";
import http from "@/api/http";
import {
  downloadAuthenticatedAsset,
  openProtectedAsset,
} from "@/utils/protectedAsset";
import notify, { confirmAction } from "@/utils/notify";
import { useAuthStore } from "@/store/auth";

export const TEACHASSIGNMENTDETAILPAGE_CONTEXT_KEY = Symbol("TeachAssignmentDetailPageContext");

export function useTeachAssignmentDetail() {
const { t } = useI18n();

const auth = useAuthStore();

const route = useRoute();

const router = useRouter();

const adminMode = computed(() => route.path.startsWith("/admin"));

const routeBase = computed(() => (adminMode.value ? "/admin" : "/teach"));

const assignmentId = computed(() => Number(route.params.id));

const assignment = ref(null);

const assignmentMetaState = ref("unknown");

const assignmentMetaForbidden = ref(false);

const assignmentCourseTitle = computed(() => {
  if (assignmentMetaState.value !== "ready") return "—";
  const courseTitle = assignment.value?.courseTitle?.trim();
  if (courseTitle) return courseTitle;
  return assignment.value?.courseId === null
    ? t("teach.assignmentDetailPage.toolbar.courseFallback")
    : "—";
});

let assignmentMetaController = null;

const submissions = ref([]);

const submissionMedia = window.matchMedia?.("(max-width: 1199px)");

const compactSubmissions = ref(submissionMedia?.matches ?? false);

const updateSubmissionLayout = (event) => {
  compactSubmissions.value = event.matches;
};

submissionMedia?.addEventListener("change", updateSubmissionLayout);

const audits = ref([]);

const peerReviewReport = ref([]);

const loadingSubmissions = ref(false);

const submissionsError = ref(false);

const auditsError = ref(false);

const loadingAudits = ref(false);

const loadingPeerReviewReport = ref(false);

const peerReviewReportError = ref(false);

const scoring = ref(false);

const pendingScores = ref(new Map());

const uncertainAi = ref(new Set());

const peerSetupUncertain = ref(false);

const peerTask = ref(null);

const peerTaskLoading = ref(false);

const peerTaskLoaded = ref(false);

const peerTaskError = ref(false);

const peerTaskNotice = ref("");

let pendingPeerSetup = null;

let peerTaskRequest = 0;

const writeUnknown = (error) =>
  !error?.response ||
  Number(error.response.status) >= 500 ||
  Number(error.response.data?.code) >= 500;

const confirmedScore = (row, expected) =>
  Number(row?.score) === expected.score &&
  row?.score != null &&
  (row.aiComment || "") === expected.comment;

const reconcilePendingScores = () => {
  if (submissionsError.value) return;
  for (const [id, expected] of pendingScores.value) {
    const row = submissions.value.find(
      (item) => Number(item.id) === Number(id),
    );
    if (row && confirmedScore(row, expected)) {
      pendingScores.value.delete(id);
      if (scoreTarget.value?.id === id) {
        closeScoreDialog();
        notify.success(t("teach.assignmentDetailPage.messages.scoreSubmitted"));
      }
    }
  }
};

const deleting = ref(false);

const settingUpPeerReview = ref(false);

const closingPeerReview = ref(false);

const applyingPeerScores = ref(false);

let operationEpoch = 0;

let disposed = false;

const captureOperation = () => {
  const epoch = operationEpoch;
  const id = assignmentId.value;
  const base = routeBase.value;
  return {
    id,
    base,
    isCurrent: () =>
      !disposed &&
      epoch === operationEpoch &&
      id === assignmentId.value &&
      base === routeBase.value,
  };
};

const aiGradingId = ref(null);

const aiResult = ref(null);

const aiResultDialogVisible = ref(false);

const auditSubmissionId = ref("");

const answerDialogVisible = ref(false);

const answerTarget = ref(null);

const scoreDialogVisible = ref(false);

const scoreTarget = ref(null);

const scoreWriteLocked = computed(
  () =>
    pendingScores.value.has(scoreTarget.value?.id) ||
    uncertainAi.value.has(scoreTarget.value?.id),
);

const scoreForm = ref({ score: 60, comment: "" });

const scoreBaseline = ref("");

const scoreInputId = "teach-assignment-score-input";

const scoreInputLabelId = "teach-assignment-score-input-label";

const scoreInputNumberRef = ref(null);

const scoreInputLabel = computed(() =>
  t("teach.assignmentDetailPage.dialog.scoreLabel"),
);

let assignmentMetaRequestId = 0;

let submissionsRequestId = 0;

let auditsRequestId = 0;

let peerReviewReportRequestId = 0;

const gradedCount = computed(
  () =>
    submissions.value.filter(
      (item) => item.score !== null && item.score !== undefined,
    ).length,
);

const ungradedCount = computed(() =>
  Math.max(0, submissions.value.length - gradedCount.value),
);

const statsCards = computed(() => [
  {
    key: "submissions",
    label: t("teach.assignmentDetailPage.summary.submissions.label"),
    hint: t("teach.assignmentDetailPage.summary.submissions.hint"),
    value:
      loadingSubmissions.value || submissionsError.value
        ? "—"
        : submissions.value.length,
  },
  {
    key: "graded",
    label: t("teach.assignmentDetailPage.summary.graded.label"),
    hint: t("teach.assignmentDetailPage.summary.graded.hint"),
    value:
      loadingSubmissions.value || submissionsError.value
        ? "—"
        : gradedCount.value,
  },
  {
    key: "pending",
    label: t("teach.assignmentDetailPage.summary.pending.label"),
    hint: t("teach.assignmentDetailPage.summary.pending.hint"),
    value:
      loadingSubmissions.value || submissionsError.value
        ? "—"
        : ungradedCount.value,
  },
]);

const formatDate = (value) => {
  if (!value) return "-";
  return dayjs(value).format("YYYY-MM-DD HH:mm");
};

const normalizeText = (value) => String(value ?? "").trim();

const submissionAnswerFull = (item) => normalizeText(item?.content);

const submissionAttachment = (item) =>
  normalizeText(item?.attachment || item?.attachmentUrl || item?.fileUrl);

const isCurrentAssignmentRequest = (requestAssignmentId, requestId, latestId) =>
  !disposed &&
  assignmentId.value === requestAssignmentId &&
  requestId === latestId;

const formatPeerScore = (value) => {
  const score = Number(value);
  if (!Number.isFinite(score)) return "-";
  return Number.isInteger(score) ? String(score) : score.toFixed(1);
};

const normalizedPeerComments = (item) =>
  Array.isArray(item?.comments)
    ? item.comments.map((comment) => normalizeText(comment)).filter(Boolean)
    : [];

const openSubmissionAttachment = async (item) => {
  const operation = captureOperation();
  const url = submissionAttachment(item);
  if (!url) return;
  try {
    await openProtectedAsset(url);
  } catch (error) {
    if (!operation.isCurrent()) return;
    notify.error(
      error.response?.data?.msg ||
        t("teach.assignmentDetailPage.messages.attachmentFailed"),
    );
  }
};

const hasSubmissionAnswer = (item) =>
  Boolean(submissionAnswerFull(item) || submissionAttachment(item));

const submissionAnswerPreview = (item) => {
  const content = submissionAnswerFull(item);
  if (content) {
    return content.length > 88 ? `${content.slice(0, 88)}...` : content;
  }
  return t("teach.assignmentDetailPage.columns.attachmentOnly");
};

const openAnswerDialog = (item) => {
  answerTarget.value = item;
  answerDialogVisible.value = true;
};

const syncScoreInputAccessibility = async () => {
  await nextTick();
  const inputEl = scoreInputNumberRef.value?.$el?.querySelector?.("input");
  if (!inputEl) return;
  inputEl.id = scoreInputId;
  inputEl.setAttribute("aria-labelledby", scoreInputLabelId);
  inputEl.setAttribute("aria-label", scoreInputLabel.value);
};

const refreshAll = async () => {
  if (
    disposed ||
    !Number.isSafeInteger(assignmentId.value) ||
    assignmentId.value <= 0 ||
    !route.path.startsWith(`${routeBase.value}/assignments/`)
  )
    return;
  await Promise.all([
    loadAssignmentMeta(),
    loadSubmissions(),
    loadAudits(auditSubmissionId.value || null),
    loadPeerReviewReport(),
    loadPeerTaskState(),
  ]);
};

const loadAssignmentMeta = async () => {
  if (
    disposed ||
    !auth.isAuthenticated ||
    !Number.isSafeInteger(assignmentId.value) ||
    assignmentId.value <= 0 ||
    !route.path.startsWith(`${routeBase.value}/assignments/`)
  )
    return;
  const operation = captureOperation();
  const requestAssignmentId = assignmentId.value;
  const requestId = ++assignmentMetaRequestId;
  assignmentMetaController?.abort();
  const controller = new window.AbortController();
  assignmentMetaController = controller;
  const isCurrent = () =>
    operation.isCurrent() &&
    isCurrentAssignmentRequest(
      requestAssignmentId,
      requestId,
      assignmentMetaRequestId,
    );
  assignment.value = null;
  assignmentMetaState.value = "loading";
  assignmentMetaForbidden.value = false;
  try {
    const { data } = await http.get("/api/assignments/teaching", {
      silentHttpError: true,
      signal: controller.signal,
    });
    if (!isCurrent()) return;
    if (!Array.isArray(data?.data))
      throw new Error("Invalid assignment metadata response");
    assignment.value =
      data.data.find((item) => Number(item.id) === requestAssignmentId) || null;
    assignmentMetaState.value = assignment.value ? "ready" : "empty";
  } catch (error) {
    if (!isCurrent()) return;
    assignment.value = null;
    assignmentMetaState.value = "error";
    assignmentMetaForbidden.value = Number(error.response?.status) === 403;
  } finally {
    if (isCurrent()) assignmentMetaController = null;
  }
};

const loadSubmissions = async () => {
  const requestAssignmentId = assignmentId.value;
  if (!Number.isFinite(requestAssignmentId) || requestAssignmentId <= 0) return;
  const requestId = ++submissionsRequestId;
  loadingSubmissions.value = true;
  submissionsError.value = false;
  try {
    const { data } = await http.get(
      `/api/assignments/${requestAssignmentId}/submissions`,
      { silentHttpError: true },
    );
    if (
      isCurrentAssignmentRequest(
        requestAssignmentId,
        requestId,
        submissionsRequestId,
      )
    ) {
      submissions.value = Array.isArray(data?.data) ? data.data : [];
      reconcilePendingScores();
    }
  } catch (error) {
    if (
      !isCurrentAssignmentRequest(
        requestAssignmentId,
        requestId,
        submissionsRequestId,
      )
    )
      return;
    submissions.value = [];
    submissionsError.value = true;
    console.error("[TeachAssignmentDetail] load submissions failed", error);
    console.warn(
      "[TeachAssignmentDetail] submissions fallback rendered",
      error,
    );
  } finally {
    if (requestId === submissionsRequestId) {
      loadingSubmissions.value = false;
    }
  }
};

const loadAudits = async (submissionId = null) => {
  const requestAssignmentId = assignmentId.value;
  if (!Number.isFinite(requestAssignmentId) || requestAssignmentId <= 0) return;
  const requestId = ++auditsRequestId;
  loadingAudits.value = true;
  auditsError.value = false;
  try {
    const params = { page: 1, size: 20 };
    const normalized = Number(submissionId);
    if (Number.isFinite(normalized) && normalized > 0) {
      params.submissionId = normalized;
    }
    const { data } = await http.get(
      `/api/assignments/${requestAssignmentId}/audits`,
      { params, silentHttpError: true },
    );
    const records = data?.data?.records;
    if (
      isCurrentAssignmentRequest(
        requestAssignmentId,
        requestId,
        auditsRequestId,
      )
    ) {
      audits.value = Array.isArray(records) ? records : [];
    }
  } catch (error) {
    if (
      !isCurrentAssignmentRequest(
        requestAssignmentId,
        requestId,
        auditsRequestId,
      )
    )
      return;
    audits.value = [];
    auditsError.value = true;
    console.error("[TeachAssignmentDetail] load audits failed", error);
    console.warn("[TeachAssignmentDetail] audits fallback rendered", error);
  } finally {
    if (requestId === auditsRequestId) {
      loadingAudits.value = false;
    }
  }
};

const loadPeerReviewReport = async () => {
  const requestAssignmentId = assignmentId.value;
  if (!Number.isFinite(requestAssignmentId) || requestAssignmentId <= 0) return;
  const requestId = ++peerReviewReportRequestId;
  loadingPeerReviewReport.value = true;
  peerReviewReportError.value = false;
  try {
    const { data } = await http.get(
      `/api/assignments/${requestAssignmentId}/peer-review/report`,
      { silentHttpError: true },
    );
    if (
      isCurrentAssignmentRequest(
        requestAssignmentId,
        requestId,
        peerReviewReportRequestId,
      )
    ) {
      peerReviewReport.value = Array.isArray(data?.data) ? data.data : [];
    }
  } catch (error) {
    console.error(
      "[TeachAssignmentDetail] load peer review report failed",
      error,
    );
    if (requestId === peerReviewReportRequestId) {
      peerReviewReport.value = [];
      peerReviewReportError.value = true;
    }
  } finally {
    if (requestId === peerReviewReportRequestId) {
      loadingPeerReviewReport.value = false;
    }
  }
};

const openScoreDialog = (item) => {
  if (scoring.value) return;
  scoreTarget.value = item;
  scoreForm.value.score = Number.isFinite(Number(item.score))
    ? Number(item.score)
    : 60;
  scoreDialogVisible.value = true;
  scoreForm.value.comment = item.aiComment || "";
  scoreBaseline.value = JSON.stringify(scoreForm.value);
};

const closeScoreDialog = () => {
  scoreDialogVisible.value = false;
  scoreTarget.value = null;
};

const mayDiscardScore = async () => {
  if (scoring.value) return false;
  if (JSON.stringify(scoreForm.value) === scoreBaseline.value) return true;
  const operation = captureOperation();
  return (
    (await confirmAction(t("teach.resourcePreparation.discardDraft"))) &&
    operation.isCurrent()
  );
};

const discardScoreDialog = async () => {
  if (await mayDiscardScore()) closeScoreDialog();
};

const beforeCloseScore = async (done) => {
  if (await mayDiscardScore()) done();
};

const submitScore = async () => {
  if (
    !scoreTarget.value ||
    scoring.value ||
    pendingScores.value.has(scoreTarget.value.id) ||
    uncertainAi.value.has(scoreTarget.value.id)
  )
    return;
  const operation = captureOperation();
  const submissionId = scoreTarget.value.id;
  const score = Number(scoreForm.value.score);
  if (
    scoreForm.value.score == null ||
    !Number.isInteger(score) ||
    score < 0 ||
    score > 100
  ) {
    notify.warning(t("teach.assignmentDetailPage.messages.invalidScore"));
    return;
  }
  const comment = scoreForm.value.comment;
  if (String(comment ?? "").length > 1000) {
    notify.warning(t("teach.assessmentWorkflow.feedbackTooLong"));
    return;
  }
  scoring.value = true;
  try {
    await http.put(`/api/submissions/${submissionId}/score`, {
      score,
      comment,
    });
    if (!operation.isCurrent()) return;
    await Promise.all([loadSubmissions(), loadAudits(submissionId)]);
    if (!operation.isCurrent()) return;
    const saved = submissions.value.find((item) => item.id === submissionId);
    if (
      submissionsError.value ||
      !confirmedScore(saved, { score, comment: comment || "" })
    )
      throw new Error("Score readback unconfirmed");
    notify.success(t("teach.assignmentDetailPage.messages.scoreSubmitted"));
    if (scoreTarget.value?.id === submissionId) closeScoreDialog();
  } catch (error) {
    if (!operation.isCurrent()) return;
    if (writeUnknown(error)) {
      pendingScores.value.set(submissionId, { score, comment: comment || "" });
      await Promise.all([loadSubmissions(), loadAudits(submissionId)]);
      if (operation.isCurrent() && pendingScores.value.has(submissionId))
        notify.warning(t("teach.assessmentWorkflow.unknownWrite"));
      return;
    }
    console.error("[TeachAssignmentDetail] submit score failed", error);
    notify.error(
      error.response?.data?.msg ||
        t("teach.assignmentDetailPage.messages.scoreSubmitFailed"),
    );
  } finally {
    if (operation.isCurrent()) scoring.value = false;
  }
};

const runAiGrade = async (item) => {
  if (
    aiGradingId.value != null ||
    uncertainAi.value.has(item.id) ||
    pendingScores.value.has(item.id)
  )
    return;
  const operation = captureOperation();
  if (!item?.content) {
    notify.warning(t("teach.assignmentDetailPage.messages.noContent"));
    return;
  }
  aiGradingId.value = item.id;
  try {
    const { data } = await http.post("/api/ai/grade", {
      assignmentId: operation.id,
      userId: item.userId,
      content: item.content,
      submissionId: item.id,
      rubric: assignment.value?.description || "",
      maxScore: 100,
    });
    if (!operation.isCurrent()) return;
    const result = data?.data || {};
    await Promise.all([loadSubmissions(), loadAudits(item.id)]);
    if (!operation.isCurrent()) return;
    const saved = submissions.value.find((row) => row.id === item.id);
    if (
      submissionsError.value ||
      !Number.isFinite(result.score) ||
      !confirmedScore(saved, {
        score: result.score,
        comment: result.comment || "",
      })
    )
      throw new Error("AI score readback unconfirmed");
    aiResult.value = {
      score: result.score,
      comment: result.comment,
      submissionId: item.id,
      userId: item.userId,
    };
    aiResultDialogVisible.value = true;
    await Promise.all([loadSubmissions(), loadAudits(item.id)]);
  } catch (error) {
    if (!operation.isCurrent()) return;
    if (writeUnknown(error)) {
      uncertainAi.value.add(item.id);
      await Promise.all([loadSubmissions(), loadAudits(item.id)]);
      if (operation.isCurrent())
        notify.warning(t("teach.assessmentWorkflow.unknownWrite"));
      return;
    }
    console.error("[TeachAssignmentDetail] ai grade failed", error);
    notify.error(
      error.response?.data?.msg ||
        t("teach.assignmentDetailPage.messages.aiFailed"),
    );
    if (error.response?.status === 409) {
      await Promise.all([loadSubmissions(), loadAudits(item.id)]);
    }
  } finally {
    if (operation.isCurrent()) aiGradingId.value = null;
  }
};

const modifyAiScore = () => {
  aiResultDialogVisible.value = false;
  const sub = submissions.value.find(
    (s) => s.id === aiResult.value?.submissionId,
  );
  if (sub) openScoreDialog(sub);
};

const exportGrades = async () => {
  const operation = captureOperation();
  try {
    await downloadAuthenticatedAsset(
      `/api/assignments/${operation.id}/submissions/export`,
      `assignment-${operation.id}-grades.xlsx`,
    );
  } catch (error) {
    if (!operation.isCurrent()) return;
    notify.error(
      error.response?.data?.msg ||
        t("teach.assignmentDetailPage.messages.exportFailed"),
    );
  }
};

const loadPeerTaskState = async () => {
  const operation = captureOperation();
  const request = ++peerTaskRequest;
  peerTaskLoading.value = true;
  peerTaskError.value = false;
  try {
    const { data } = await http.get(
      `/api/assignments/${operation.id}/peer-review/task`,
      { silentHttpError: true },
    );
    if (!operation.isCurrent() || request !== peerTaskRequest) return;
    if (data?.code !== 0) throw new Error("Invalid peer task response");
    const task = data.data;
    if (
      task !== null &&
      (!Number.isSafeInteger(task?.id) ||
        task.id <= 0 ||
        task.assignmentId !== operation.id ||
        !["OPEN", "CLOSED"].includes(task.status) ||
        !Number.isSafeInteger(task.peerCount) ||
        task.peerCount <= 0 ||
        !Number.isSafeInteger(task.maxScore) ||
        task.maxScore <= 0 ||
        !Number.isSafeInteger(task.assignmentCount) ||
        task.assignmentCount < 0)
    )
      throw new Error("Invalid peer task snapshot");
    peerTask.value = task;
    peerTaskLoaded.value = true;
    peerTaskNotice.value = task
      ? t(
          task.status === "CLOSED"
            ? "teach.peerTaskState.closed"
            : task.assignmentCount > 0
              ? "teach.peerTaskState.open"
              : "teach.peerTaskState.empty",
        )
      : "";
    if (!peerSetupUncertain.value || !pendingPeerSetup) return;
    // The database enforces one task per assignment. A committed OPEN task with
    // allocations and the requested rules confirms current state, not request identity.
    if (
      task?.status === "OPEN" &&
      (!pendingPeerSetup.id || task.id === pendingPeerSetup.id) &&
      task.assignmentCount > 0 &&
      task.peerCount === pendingPeerSetup.peerCount &&
      task.maxScore === pendingPeerSetup.maxScore &&
      (task.rubric || "") === pendingPeerSetup.rubric
    ) {
      peerSetupUncertain.value = false;
      pendingPeerSetup = null;
      peerTaskNotice.value = t("teach.peerTaskState.readbackMatched");
      return true;
    } else if (task?.status === "CLOSED") {
      peerSetupUncertain.value = false;
      pendingPeerSetup = null;
    } else {
      // A null/empty snapshot cannot prove that a timed-out mutation has finished.
      peerTaskNotice.value = t(
        task
          ? "teach.peerTaskState.unmatched"
          : "teach.peerTaskState.absentUnknown",
      );
    }
  } catch {
    if (operation.isCurrent() && request === peerTaskRequest)
      peerTaskError.value = true;
  } finally {
    if (operation.isCurrent() && request === peerTaskRequest)
      peerTaskLoading.value = false;
  }
};

const setupPeerReview = async () => {
  if (
    settingUpPeerReview.value ||
    peerSetupUncertain.value ||
    peerTaskLoading.value ||
    !peerTaskLoaded.value ||
    peerTaskError.value ||
    (peerTask.value &&
      (peerTask.value.status === "CLOSED" ||
        peerTask.value.assignmentCount !== 0))
  )
    return;
  const operation = captureOperation();
  settingUpPeerReview.value = true;
  try {
    if (
      !(await confirmAction(
        t("teach.assignmentDetailPage.messages.peerReviewConfirm"),
      ))
    )
      return;
    if (!operation.isCurrent()) return;
    pendingPeerSetup =
      peerTask.value?.status === "OPEN"
        ? {
            peerCount: peerTask.value.peerCount,
            maxScore: peerTask.value.maxScore,
            rubric: peerTask.value.rubric || "",
          }
        : { peerCount: 2, maxScore: 100, rubric: "" };
    const { data } = await http.post(
      `/api/assignments/${operation.id}/peer-review/setup`,
      { ...pendingPeerSetup },
    );
    if (!operation.isCurrent()) return;
    const task = data?.data;
    if (
      !Number.isSafeInteger(Number(task?.id)) ||
      Number(task.id) <= 0 ||
      Number(task.assignmentId) !== operation.id ||
      task.status !== "OPEN"
    )
      throw new Error("Peer setup unconfirmed");
    pendingPeerSetup.id = Number(task.id);
    peerSetupUncertain.value = true;
    const [verified] = await Promise.all([
      loadPeerTaskState(),
      loadPeerReviewReport(),
    ]);
    if (operation.isCurrent() && verified)
      notify.success(
        t("teach.assignmentDetailPage.messages.peerReviewCreated"),
      );
  } catch (error) {
    if (!operation.isCurrent()) return;
    if (writeUnknown(error)) {
      peerSetupUncertain.value = true;
      await Promise.all([loadPeerReviewReport(), loadPeerTaskState()]);
      if (operation.isCurrent() && peerSetupUncertain.value)
        notify.warning(t("teach.assessmentWorkflow.unknownWrite"));
      return;
    }
    pendingPeerSetup = null;
    notify.error(
      error.response?.data?.msg ||
        t("teach.assignmentDetailPage.messages.peerReviewFailed"),
    );
  } finally {
    if (operation.isCurrent()) settingUpPeerReview.value = false;
  }
};

const closePeerReview = async () => {
  if (
    closingPeerReview.value ||
    peerTaskLoading.value ||
    peerTaskError.value ||
    peerTask.value?.status !== "OPEN"
  ) {
    return;
  }
  const operation = captureOperation();
  closingPeerReview.value = true;
  try {
    const confirmed = await confirmAction(
      t("teach.assignmentDetailPage.messages.closePeerReviewConfirm"),
    );
    if (!confirmed || !operation.isCurrent()) return;
    await http.put(`/api/assignments/${operation.id}/peer-review/close`);
    if (!operation.isCurrent()) return;
    await Promise.all([loadPeerTaskState(), loadPeerReviewReport()]);
    if (operation.isCurrent()) {
      notify.success(t("teach.assignmentDetailPage.messages.peerReviewClosed"));
    }
  } catch (error) {
    if (!operation.isCurrent()) return;
    notify.error(
      error.response?.data?.msg ||
        t("teach.assignmentDetailPage.messages.closePeerReviewFailed"),
    );
  } finally {
    if (operation.isCurrent()) closingPeerReview.value = false;
  }
};

const applyPeerReviewScores = async () => {
  if (
    applyingPeerScores.value ||
    peerTaskLoading.value ||
    peerTaskError.value ||
    peerTask.value?.status !== "CLOSED" ||
    peerReviewReport.value.length === 0
  ) {
    return;
  }
  const operation = captureOperation();
  applyingPeerScores.value = true;
  try {
    const confirmed = await confirmAction(
      t("teach.assignmentDetailPage.messages.applyPeerScoresConfirm"),
    );
    if (!confirmed || !operation.isCurrent()) return;
    const { data } = await http.post(
      `/api/assignments/${operation.id}/peer-review/apply-scores`,
    );
    if (!operation.isCurrent()) return;
    const result = data?.data || {};
    await Promise.all([loadSubmissions(), loadPeerReviewReport()]);
    if (operation.isCurrent()) {
      notify.success(
        t("teach.assignmentDetailPage.messages.peerScoresApplied", {
          applied: Number(result.appliedCount ?? 0),
          skipped: Number(result.skippedCount ?? 0),
        }),
      );
    }
  } catch (error) {
    if (!operation.isCurrent()) return;
    notify.error(
      error.response?.data?.msg ||
        t("teach.assignmentDetailPage.messages.applyPeerScoresFailed"),
    );
  } finally {
    if (operation.isCurrent()) applyingPeerScores.value = false;
  }
};

const deleteAssignment = async () => {
  if (deleting.value) return;
  const operation = captureOperation();
  if (!Number.isFinite(assignmentId.value) || assignmentId.value <= 0) {
    return;
  }
  deleting.value = true;
  try {
    const confirmed = await confirmAction(
      t("teach.assignmentDetailPage.messages.deleteConfirm"),
    );
    if (!confirmed || !operation.isCurrent()) {
      return;
    }
    await http.delete(`/api/assignments/${operation.id}`);
    if (!operation.isCurrent()) return;
    notify.success(t("teach.assignmentDetailPage.messages.deleted"));
    router.push(`${operation.base}/assignments`);
  } catch (error) {
    if (!operation.isCurrent()) return;
    console.error("[TeachAssignmentDetail] delete failed", error);
    notify.error(
      error.response?.data?.msg ||
        t("teach.assignmentDetailPage.messages.deleteFailed"),
    );
  } finally {
    if (operation.isCurrent()) deleting.value = false;
  }
};

watch(
  [
    assignmentId,
    routeBase,
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.profile?.role,
    () => auth.isAuthenticated,
  ],
  async () => {
    operationEpoch++;
    assignmentMetaRequestId++;
    assignmentMetaController?.abort();
    assignmentMetaController = null;
    assignmentMetaState.value = "unknown";
    assignmentMetaForbidden.value = false;
    submissionsRequestId++;
    auditsRequestId++;
    peerReviewReportRequestId++;
    loadingSubmissions.value = false;
    submissionsError.value = false;
    auditsError.value = false;
    loadingAudits.value = false;
    loadingPeerReviewReport.value = false;
    settingUpPeerReview.value = false;
    closingPeerReview.value = false;
    applyingPeerScores.value = false;
    deleting.value = false;
    scoring.value = false;
    pendingScores.value = new Map();
    uncertainAi.value = new Set();
    peerSetupUncertain.value = false;
    peerTask.value = null;
    peerTaskLoading.value = false;
    peerTaskLoaded.value = false;
    peerTaskError.value = false;
    peerTaskNotice.value = "";
    pendingPeerSetup = null;
    peerTaskRequest++;
    aiGradingId.value = null;
    aiResult.value = null;
    aiResultDialogVisible.value = false;
    scoreTarget.value = null;
    assignment.value = null;
    submissions.value = [];
    audits.value = [];
    peerReviewReport.value = [];
    peerReviewReportError.value = false;
    auditSubmissionId.value = "";
    answerDialogVisible.value = false;
    answerTarget.value = null;
    scoreDialogVisible.value = false;
    scoreForm.value = { score: 60, comment: "" };
    if (auth.isAuthenticated) await refreshAll();
  },
  { immediate: true, flush: "sync" },
);

onBeforeUnmount(() => {
  submissionMedia?.removeEventListener("change", updateSubmissionLayout);
  disposed = true;
  operationEpoch++;
  assignmentMetaRequestId++;
  assignmentMetaController?.abort();
  assignmentMetaController = null;
  submissionsRequestId++;
  auditsRequestId++;
  peerReviewReportRequestId++;
});

watch(scoreDialogVisible, (visible) => {
  if (!visible) return;
  void syncScoreInputAccessibility();
});

  return {
    t,
    auth,
    route,
    router,
    adminMode,
    routeBase,
    assignmentId,
    assignment,
    assignmentMetaState,
    assignmentMetaForbidden,
    assignmentCourseTitle,
    assignmentMetaController,
    submissions,
    submissionMedia,
    compactSubmissions,
    updateSubmissionLayout,
    audits,
    peerReviewReport,
    loadingSubmissions,
    submissionsError,
    auditsError,
    loadingAudits,
    loadingPeerReviewReport,
    peerReviewReportError,
    scoring,
    pendingScores,
    uncertainAi,
    peerSetupUncertain,
    peerTask,
    peerTaskLoading,
    peerTaskLoaded,
    peerTaskError,
    peerTaskNotice,
    pendingPeerSetup,
    peerTaskRequest,
    writeUnknown,
    confirmedScore,
    reconcilePendingScores,
    deleting,
    settingUpPeerReview,
    closingPeerReview,
    applyingPeerScores,
    operationEpoch,
    disposed,
    captureOperation,
    aiGradingId,
    aiResult,
    aiResultDialogVisible,
    auditSubmissionId,
    answerDialogVisible,
    answerTarget,
    scoreDialogVisible,
    scoreTarget,
    scoreWriteLocked,
    scoreForm,
    scoreBaseline,
    scoreInputId,
    scoreInputLabelId,
    scoreInputNumberRef,
    scoreInputLabel,
    assignmentMetaRequestId,
    submissionsRequestId,
    auditsRequestId,
    peerReviewReportRequestId,
    gradedCount,
    ungradedCount,
    statsCards,
    formatDate,
    normalizeText,
    submissionAnswerFull,
    submissionAttachment,
    isCurrentAssignmentRequest,
    formatPeerScore,
    normalizedPeerComments,
    openSubmissionAttachment,
    hasSubmissionAnswer,
    submissionAnswerPreview,
    openAnswerDialog,
    syncScoreInputAccessibility,
    refreshAll,
    loadAssignmentMeta,
    loadSubmissions,
    loadAudits,
    loadPeerReviewReport,
    openScoreDialog,
    closeScoreDialog,
    mayDiscardScore,
    discardScoreDialog,
    beforeCloseScore,
    submitScore,
    runAiGrade,
    modifyAiScore,
    exportGrades,
    loadPeerTaskState,
    setupPeerReview,
    closePeerReview,
    applyPeerReviewScores,
    deleteAssignment,
  };
}
