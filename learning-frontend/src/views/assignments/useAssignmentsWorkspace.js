import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "@/store/auth";
import {
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
  useRoute,
  useRouter,
} from "vue-router";
import { ElMessageBox } from "element-plus";
import dayjs from "dayjs";
import {
  fetchLearningAssignments,
  submitAssignment as submitLearningAssignment,
} from "@/api/assignmentApi";
import http from "@/api/http";
import notify from "@/utils/notify";
import { downloadAuthenticatedAsset } from "@/utils/protectedAsset";

export const ASSIGNMENTS_CONTEXT_KEY = Symbol("AssignmentsContext");

export function useAssignmentsWorkspace() {
const auth = useAuthStore();

const assignments = ref([]);

const submitUncertain = ref(false);

let uncertainSnapshot = null;

let accountEpoch = 0;

const loading = ref(false);

const submitting = ref(false);

const loadError = ref(false);

const { t } = useI18n();

const route = useRoute();

const router = useRouter();

const activeFilter = ref("pending");

const submitDialogVisible = ref(false);

const submitTarget = ref(null);

const feedbackTarget = ref(null);

const downloadingAttachment = ref(false);

let disposed = false;

let submitEpoch = 0;

let assignmentsRequestId = 0;

let quizzesRequestId = 0;

let initialSubmitContent = "";

const confirmingClose = ref(false);

const fileInputRef = ref(null);

const submitForm = ref({
  content: "",
  file: null,
  fileName: "",
});

const requestedAssignmentId = computed(() =>
  route.query.assignmentId ? Number(route.query.assignmentId) : null,
);

const courseQuizzes = ref([]);

const pendingCount = computed(
  () => assignments.value.filter((item) => !item.submitted).length,
);

const gradedCount = computed(
  () => assignments.value.filter((item) => item.graded).length,
);

const sortedAssignments = computed(() =>
  [...assignments.value].sort((a, b) => sortWeight(a) - sortWeight(b)),
);

const focusAssignment = computed(
  () =>
    sortedAssignments.value.find(
      (item) => Number(item.id) === requestedAssignmentId.value,
    ) ||
    sortedAssignments.value.find((item) => !item.submitted) ||
    sortedAssignments.value[0] ||
    null,
);

const focusCourseName = computed(
  () =>
    focusAssignment.value?.courseTitle ||
    t("assignmentsPage.states.unknownCourse"),
);

const focusCourseId = computed(() => focusAssignment.value?.courseId || null);

const focusCourseHint = computed(() =>
  focusAssignment.value
    ? t("assignmentsPage.card.deadline", {
        time: formatDateTime(focusAssignment.value.deadline),
      })
    : t("assignmentsPage.workspace.focusHint"),
);

const continueLearningTo = computed(() =>
  focusCourseId.value ? `/course/${focusCourseId.value}` : "/courses",
);

const refreshAssignmentsTo = computed(() => ({
  path: "/assignments",
  hash: "#assignment-board",
  query: route.query,
}));

const upcomingAssignments = computed(() =>
  [...assignments.value]
    .filter((item) => !item.graded)
    .sort((a, b) => new Date(a.deadline || 0) - new Date(b.deadline || 0))
    .slice(0, 3),
);

const completionRate = computed(() => {
  if (!assignments.value.length) {
    return "0%";
  }
  return `${Math.round((gradedCount.value / assignments.value.length) * 100)}%`;
});

const summaryTotal = computed(() =>
  loadError.value ? "—" : assignments.value.length,
);

const summaryPending = computed(() =>
  loadError.value ? "—" : pendingCount.value,
);

const summaryGraded = computed(() =>
  loadError.value ? "—" : gradedCount.value,
);

const summaryCompletion = computed(() =>
  loadError.value ? "—" : completionRate.value,
);

const submittedCount = computed(
  () =>
    assignments.value.filter((item) => item.submitted && !item.graded).length,
);

const filterTabs = computed(() => [
  {
    key: "pending",
    label: t("assignmentsPage.status.pending"),
    count: pendingCount.value,
  },
  {
    key: "submitted",
    label: t("assignmentsPage.status.submitted"),
    count: submittedCount.value,
  },
  {
    key: "graded",
    label: t("assignmentsPage.status.graded"),
    count: gradedCount.value,
  },
  {
    key: "all",
    label: t("common.all"),
    count: assignments.value.length,
  },
]);

const resolveFilterByAssignment = (assignment) => {
  if (!assignment) {
    return assignments.value.some((item) => !item.submitted)
      ? "pending"
      : "all";
  }
  if (assignment.graded) return "graded";
  if (assignment.submitted) return "submitted";
  return "pending";
};

const filteredAssignments = computed(() => {
  if (activeFilter.value === "pending") {
    return sortedAssignments.value.filter((item) => !item.submitted);
  }
  if (activeFilter.value === "submitted") {
    return sortedAssignments.value.filter(
      (item) => item.submitted && !item.graded,
    );
  }
  if (activeFilter.value === "graded") {
    return sortedAssignments.value.filter((item) => item.graded);
  }
  return sortedAssignments.value;
});

const sortWeight = (item) => {
  if (!item.submitted) return 0;
  if (!item.graded) return 1;
  return 2;
};

const formatDateTime = (value) => {
  if (!value) return "-";
  return dayjs(value).format("YYYY-MM-DD HH:mm");
};

const statusText = (item) => {
  if (item.graded) return t("assignmentsPage.status.graded");
  if (item.submitted) return t("assignmentsPage.status.submitted");
  return t("assignmentsPage.status.pending");
};

const statusClass = (item) => {
  if (item.graded) return "graded";
  if (item.submitted) return "submitted";
  return "pending";
};

const resetSubmitForm = () => {
  submitUncertain.value = false;
  uncertainSnapshot = null;
  submitForm.value = {
    content: "",
    file: null,
    fileName: "",
  };
  if (fileInputRef.value) {
    fileInputRef.value.value = "";
  }
};

const openSubmitDialog = async (item) => {
  if (item?.graded) {
    notify.warning("该作业已批改，无法重新提交");
    feedbackTarget.value = item;
    return;
  }
  if (
    submitting.value ||
    confirmingClose.value ||
    (submitDialogVisible.value && submitTarget.value?.id === item?.id)
  )
    return;
  const account = accountEpoch;
  if (hasUnsavedSubmission() && !(await allowDiscardSubmission())) return;
  if (disposed || account !== accountEpoch) return;

  // Increment epoch to track this dialog instance
  submitEpoch += 1;
  const epoch = submitEpoch;
  const targetId = item?.id;

  // Set target and show dialog immediately
  submitTarget.value = item;
  submitDialogVisible.value = true;

  // Load initial content
  submitForm.value.content =
    item?.content ??
    item?.submission?.content ??
    item?.submissionContent ??
    item?.answer ??
    "";
  submitForm.value.file = null;
  submitForm.value.fileName = "";
  initialSubmitContent = submitForm.value.content;
  submitUncertain.value = false;
  uncertainSnapshot = null;
  if (fileInputRef.value) {
    fileInputRef.value.value = "";
  }

  // Verify we're still on the same dialog after async load
  // (user might have clicked another assignment)
  if (
    disposed ||
    epoch !== submitEpoch ||
    submitTarget.value?.id !== targetId
  ) {
    return;
  }
};

const hasUnsavedSubmission = () =>
  submitDialogVisible.value &&
  (submitForm.value.content !== initialSubmitContent ||
    !!submitForm.value.file);

const allowDiscardSubmission = async () => {
  if (!hasUnsavedSubmission()) return true;
  if (confirmingClose.value) return false;
  const epoch = submitEpoch;
  confirmingClose.value = true;
  try {
    await ElMessageBox.confirm(
      t("assignmentsPage.dialog.discardMessage"),
      t("assignmentsPage.dialog.discardTitle"),
      {
        confirmButtonText: t("assignmentsPage.dialog.discardConfirm"),
        cancelButtonText: t("assignmentsPage.dialog.keepEditing"),
        type: "warning",
        customClass: "assignment-discard-confirm",
      },
    );
    return !disposed && epoch === submitEpoch;
  } catch {
    return false;
  } finally {
    if (epoch === submitEpoch) confirmingClose.value = false;
  }
};

const confirmSubmitClose = async (done) => {
  if (submitting.value || !(await allowDiscardSubmission())) return;
  done();
};

const closeSubmitDialog = () =>
  confirmSubmitClose(() => {
    submitDialogVisible.value = false;
    clearClosedSubmitDialog();
  });

const clearClosedSubmitDialog = () => {
  if (submitDialogVisible.value || !submitTarget.value) return;
  submitEpoch += 1;
  submitting.value = false;
  submitTarget.value = null;
  resetSubmitForm();
};

const downloadFeedbackAttachment = async () => {
  const target = feedbackTarget.value;
  if (!target?.attachment || downloadingAttachment.value) return;
  downloadingAttachment.value = true;
  try {
    const url = new URL(target.attachment, window.location.origin);
    const name = decodeURIComponent(
      url.pathname.split("/").pop() || "attachment",
    );
    await downloadAuthenticatedAsset(target.attachment, name);
  } catch {
    if (!disposed && feedbackTarget.value === target) {
      notify.error(t("assignmentsPage.feedback.attachmentFailed"));
    }
  } finally {
    if (!disposed) downloadingAttachment.value = false;
  }
};

const handleFileChange = (event) => {
  const file = event.target.files?.[0] || null;
  submitForm.value.file = file;
  submitForm.value.fileName = file?.name || "";
};

const pickAttachment = () => {
  fileInputRef.value?.click();
};

const clearAttachment = () => {
  submitForm.value.file = null;
  submitForm.value.fileName = "";
  if (fileInputRef.value) {
    fileInputRef.value.value = "";
  }
};

const loadAssignments = async () => {
  const requestId = ++assignmentsRequestId;
  loading.value = true;
  loadError.value = false;
  try {
    const { data } = await fetchLearningAssignments({ silentHttpError: true });
    if (disposed || requestId !== assignmentsRequestId) return;
    assignments.value = Array.isArray(data?.data) ? data.data : [];
    const requested = assignments.value.find(
      (item) => Number(item.id) === requestedAssignmentId.value,
    );
    activeFilter.value = resolveFilterByAssignment(requested);
  } catch (error) {
    if (disposed || requestId !== assignmentsRequestId) return;
    console.error("[Assignments] load failed", error);
    assignments.value = [];
    loadError.value = true;
    console.warn("[Assignments] empty fallback rendered", error);
  } finally {
    if (!disposed && requestId === assignmentsRequestId) loading.value = false;
  }
};

const focusAssignmentById = (assignmentId) => {
  const assignment = assignments.value.find(
    (item) => Number(item.id) === Number(assignmentId),
  );
  activeFilter.value = resolveFilterByAssignment(assignment);
  return router.replace({
    path: "/assignments",
    query: assignmentId ? { assignmentId: String(assignmentId) } : {},
  });
};

const openAssignmentSubmissionFlow = async (assignment) => {
  if (
    submitting.value ||
    confirmingClose.value ||
    (submitDialogVisible.value && submitTarget.value?.id === assignment?.id)
  )
    return;
  const account = accountEpoch;
  if (hasUnsavedSubmission() && !(await allowDiscardSubmission())) return;
  if (disposed || account !== accountEpoch) return;
  submitDialogVisible.value = false;
  clearClosedSubmitDialog();
  const epoch = submitEpoch;
  await focusAssignmentById(assignment?.id);
  if (
    disposed ||
    epoch !== submitEpoch ||
    Number(route.query.assignmentId) !== Number(assignment?.id)
  )
    return;
  await openSubmitDialog(assignment);
};

const recoverSubmission = async (snapshot = uncertainSnapshot) => {
  if (!snapshot) return false;
  const epoch = submitEpoch;
  try {
    const { data } = await fetchLearningAssignments({ silentHttpError: true });
    if (
      disposed ||
      epoch !== submitEpoch ||
      submitTarget.value?.id !== snapshot.id
    )
      return false;
    if (!Array.isArray(data?.data)) return false;
    assignments.value = data.data;
    const latest = data.data.find(
      (item) => Number(item.id) === Number(snapshot.id),
    );
    // An existing submitted row is not evidence that this re-submission committed.
    // New files have no server-issued identity available until a successful reply.
    const changed =
      !snapshot.previouslySubmitted ||
      snapshot.previousContent !== snapshot.content;
    if (
      !snapshot.file &&
      changed &&
      latest?.submitted &&
      latest.submissionId != null &&
      latest.content === snapshot.content
    ) {
      notify.success(t("assignmentsPage.messages.submitSuccess"));
      submitDialogVisible.value = false;
      clearClosedSubmitDialog();
      activeFilter.value = resolveFilterByAssignment(latest);
      return true;
    }
  } catch {
    // Preserve the frozen draft when the authoritative read is unavailable.
  }
  return false;
};

const checkSubmission = async () => {
  if (submitting.value) return;
  const epoch = submitEpoch;
  submitting.value = true;
  try {
    if (!(await recoverSubmission()) && epoch === submitEpoch)
      notify.warning(t("assignmentsPage.messages.submitUnknown"));
  } finally {
    if (epoch === submitEpoch) submitting.value = false;
  }
};

const submitAssignment = async () => {
  if (
    !submitTarget.value ||
    submitting.value ||
    confirmingClose.value ||
    submitUncertain.value
  ) {
    return;
  }

  // Validation constants
  const MAX_CONTENT_LENGTH = 10000;
  const MAX_FILE_SIZE = 50 * 1024 * 1024; // 50MB

  const content = submitForm.value.content?.trim() || "";
  const file = submitForm.value.file;

  // Basic validation
  if (!content && !file) {
    notify.warning(t("assignmentsPage.messages.validation"));
    return;
  }

  // Content length validation
  if (content.length > MAX_CONTENT_LENGTH) {
    notify.error(
      t("assignmentsPage.validation.contentTooLong", {
        max: MAX_CONTENT_LENGTH,
      }) || `内容过长，最多允许 ${MAX_CONTENT_LENGTH} 个字符`,
    );
    return;
  }

  // File size validation
  if (file && file.size > MAX_FILE_SIZE) {
    notify.error(
      t("assignmentsPage.validation.fileTooLarge", {
        size: Math.round(file.size / 1024 / 1024),
      }) ||
        `文件过大 (${Math.round(file.size / 1024 / 1024)}MB)，最大允许 50MB`,
    );
    return;
  }

  submitting.value = true;
  const epoch = submitEpoch;
  const targetId = submitTarget.value.id;
  const snapshot = {
    id: targetId,
    content,
    file,
    previouslySubmitted: Boolean(submitTarget.value.submitted),
    previousContent: submitTarget.value.content ?? "",
  };
  const isCurrent = () =>
    !disposed && epoch === submitEpoch && submitTarget.value?.id === targetId;
  try {
    const formData = new FormData();
    formData.append("assignmentId", String(targetId));
    if (content) {
      formData.append("content", content);
    }
    if (file) {
      formData.append("attachment", file);
    }

    await submitLearningAssignment(formData, { silentHttpError: true });
    if (!isCurrent()) return;
    notify.success(t("assignmentsPage.messages.submitSuccess"));
    submitDialogVisible.value = false;
    clearClosedSubmitDialog();
    await loadAssignments();
  } catch (error) {
    if (!isCurrent()) return;
    if (error?.response?.status >= 400 && error.response.status < 500) {
      notify.error(
        error.response?.data?.msg || t("assignmentsPage.messages.submitFailed"),
      );
    } else {
      submitUncertain.value = true;
      uncertainSnapshot = snapshot;
      if (!(await recoverSubmission(snapshot)) && isCurrent())
        notify.warning(t("assignmentsPage.messages.submitUnknown"));
    }
  } finally {
    if (!disposed && epoch === submitEpoch) submitting.value = false;
  }
};

const loadCourseQuizzes = async (courseId) => {
  const requestId = ++quizzesRequestId;
  courseQuizzes.value = [];
  if (!courseId) {
    courseQuizzes.value = [];
    return;
  }
  try {
    const { data } = await http.get(`/api/quizzes/course/${courseId}`);
    if (disposed || requestId !== quizzesRequestId) return;
    courseQuizzes.value = Array.isArray(data?.data)
      ? data.data.filter((q) => q.status === "PUBLISHED")
      : [];
  } catch {
    if (!disposed && requestId === quizzesRequestId) courseQuizzes.value = [];
  }
};

const refreshAccount = () => {
  ++accountEpoch;
  ++submitEpoch;
  ++assignmentsRequestId;
  ++quizzesRequestId;
  assignments.value = [];
  courseQuizzes.value = [];
  feedbackTarget.value = null;
  submitTarget.value = null;
  submitDialogVisible.value = false;
  submitting.value = false;
  confirmingClose.value = false;
  downloadingAttachment.value = false;
  loading.value = false;
  loadError.value = false;
  resetSubmitForm();
  if (auth.isAuthenticated) void loadAssignments();
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.isAuthenticated,
  ],
  refreshAccount,
  { flush: "sync" },
);

onMounted(refreshAccount);

watch(
  focusCourseId,
  (courseId) => {
    loadCourseQuizzes(courseId);
  },
  { immediate: true },
);

watch(
  () => route.query.assignmentId,
  (value) => {
    if (submitTarget.value && Number(value) !== Number(submitTarget.value.id)) {
      submitDialogVisible.value = false;
      clearClosedSubmitDialog();
    }
    if (!assignments.value.length) return;
    const assignment = assignments.value.find(
      (item) => Number(item.id) === Number(value),
    );
    if (assignment) {
      activeFilter.value = resolveFilterByAssignment(assignment);
    }
  },
);

onBeforeUnmount(() => {
  disposed = true;
  submitEpoch += 1;
  assignmentsRequestId += 1;
  quizzesRequestId += 1;
});

onBeforeRouteLeave(() => (submitting.value ? true : allowDiscardSubmission()));

onBeforeRouteUpdate((to, from) =>
  to.query.assignmentId === from.query.assignmentId || submitting.value
    ? true
    : allowDiscardSubmission(),
);

  return {
    assignments,
    submitUncertain,
    loading,
    submitting,
    loadError,
    t,
    router,
    activeFilter,
    submitDialogVisible,
    submitTarget,
    feedbackTarget,
    downloadingAttachment,
    fileInputRef,
    submitForm,
    courseQuizzes,
    sortedAssignments,
    focusAssignment,
    focusCourseName,
    focusCourseHint,
    continueLearningTo,
    refreshAssignmentsTo,
    upcomingAssignments,
    summaryTotal,
    summaryPending,
    summaryGraded,
    summaryCompletion,
    filterTabs,
    filteredAssignments,
    formatDateTime,
    statusText,
    statusClass,
    openSubmitDialog,
    confirmSubmitClose,
    closeSubmitDialog,
    clearClosedSubmitDialog,
    downloadFeedbackAttachment,
    handleFileChange,
    pickAttachment,
    clearAttachment,
    loadAssignments,
    focusAssignmentById,
    openAssignmentSubmissionFlow,
    checkSubmission,
    submitAssignment,
  };
}
