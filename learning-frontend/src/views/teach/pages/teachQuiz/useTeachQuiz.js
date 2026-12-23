import { computed, ref, onMounted, onUnmounted, watch } from "vue";
import { useI18n } from "vue-i18n";
import { onBeforeRouteLeave } from "vue-router";
import dayjs from "dayjs";
import { ElMessageBox } from "element-plus";
import http from "@/api/http";
import notify, { confirmAction } from "@/utils/notify";
import { useAuthStore } from "@/store/auth";

export function useTeachQuiz() {
const { t } = useI18n();

const auth = useAuthStore();

const courses = ref([]);

const coursesLoading = ref(false);

const coursesError = ref("");

const selectedCourseId = ref("");

const acceptedCourseId = ref("");

const quizzes = ref([]);

const loading = ref(false);

const listLoadError = ref("");

const showCreateDialog = ref(false);

const creating = ref(false);

const createUncertain = ref(false);

const createForm = ref({
  title: "",
  description: "",
  durationMinutes: 30,
  shuffleQuestions: false,
});

const emptyCreateForm = () => ({
  title: "",
  description: "",
  durationMinutes: 30,
  shuffleQuestions: false,
});

const mayDiscardCreate = async () => {
  if (creating.value) return false;
  if (JSON.stringify(createForm.value) === JSON.stringify(emptyCreateForm()))
    return true;
  const epoch = courseEpoch;
  return (
    (await confirmAction(t("teach.resourcePreparation.discardDraft"))) &&
    !disposed &&
    epoch === courseEpoch
  );
};

const closeCreateDialog = async () => {
  if (await mayDiscardCreate()) showCreateDialog.value = false;
};

const beforeCloseCreate = async (done) => {
  if (await mayDiscardCreate()) done();
};

const showDetailDialog = ref(false);

const detailQuiz = ref(null);

const detailCourseId = ref("");

const editQuestions = ref([]);

const questionsBaseline = ref("");

const saving = ref(false);

const questionsUncertain = ref(false);

const pendingQuestionPayload = ref(null);

const detailLoading = ref(false);

const detailLoadError = ref("");

const showResultsDialog = ref(false);

const resultsQuiz = ref(null);

const results = ref([]);

const loadingResults = ref(false);

const resultsLoadError = ref("");

const publishingTokens = ref(new Map());

let disposed = false;

let teachingRequestId = 0;

let courseRequestId = 0;

let courseEpoch = 0;

let detailRequestId = 0;

let resultsRequestId = 0;

let createToken = 0;

let publishToken = 0;

let courseSelectionId = 0;

const formatDate = (v) => (v ? dayjs(v).format("YYYY-MM-DD HH:mm") : "-");

const statusLabel = (s) =>
  ({
    DRAFT: t("teachQuizPage.status.draft"),
    PUBLISHED: t("teachQuizPage.status.published"),
    CLOSED: t("teachQuizPage.status.closed"),
  })[s] || s;

const statusClass = (s) =>
  ({ DRAFT: "badge-gray", PUBLISHED: "badge-green", CLOSED: "badge-red" })[s] ||
  "";

const loadTeachingCourses = async () => {
  if (disposed || !auth.isAuthenticated) return;
  const requestId = ++teachingRequestId;
  coursesLoading.value = true;
  coursesError.value = "";
  try {
    const { data } = await http.get("/api/courses/teaching", {
      silentHttpError: true,
    });
    if (!disposed && requestId === teachingRequestId) {
      courses.value = Array.isArray(data?.data) ? data.data : [];
    }
  } catch (e) {
    console.warn("[TeachQuiz] question load failed", e);
    if (!disposed && requestId === teachingRequestId) {
      courses.value = [];
      coursesError.value =
        e?.response?.data?.msg || t("teachQuizPage.messages.loadFailed");
      notify.error(t("teachQuizPage.messages.loadFailed"));
    }
  } finally {
    if (!disposed && requestId === teachingRequestId)
      coursesLoading.value = false;
  }
};

onMounted(loadTeachingCourses);

onUnmounted(() => {
  disposed = true;
  teachingRequestId += 1;
  courseEpoch += 1;
  courseRequestId += 1;
  detailRequestId += 1;
  resultsRequestId += 1;
});

const isSameCourse = (courseId) =>
  String(acceptedCourseId.value) === String(courseId);

const isCurrentCourse = (courseId, epoch) =>
  !disposed && epoch === courseEpoch && isSameCourse(courseId);

const isSameDetailTarget = (courseId, quizId) =>
  !disposed &&
  showDetailDialog.value &&
  isSameCourse(courseId) &&
  String(detailCourseId.value) === String(courseId) &&
  String(detailQuiz.value?.id) === String(quizId);

const isSameResultsTarget = (quizId) =>
  !disposed &&
  showResultsDialog.value &&
  String(resultsQuiz.value?.id) === String(quizId);

const isPublishing = (quizId) => publishingTokens.value.has(quizId);

const beginPublishing = (quizId) => {
  const token = ++publishToken;
  const next = new Map(publishingTokens.value);
  next.set(quizId, token);
  publishingTokens.value = next;
  return token;
};

const finishPublishing = (quizId, token) => {
  if (publishingTokens.value.get(quizId) !== token) return;
  const next = new Map(publishingTokens.value);
  next.delete(quizId);
  publishingTokens.value = next;
};

const canSaveDetail = computed(
  () =>
    showDetailDialog.value &&
    !detailLoading.value &&
    !detailLoadError.value &&
    !saving.value &&
    !questionsUncertain.value &&
    Boolean(detailQuiz.value?.id) &&
    isSameDetailTarget(detailCourseId.value, detailQuiz.value.id),
);

const resetDetailState = () => {
  detailRequestId += 1;
  showDetailDialog.value = false;
  detailQuiz.value = null;
  detailCourseId.value = "";
  editQuestions.value = [];
  questionsBaseline.value = "";
  detailLoading.value = false;
  detailLoadError.value = "";
  saving.value = false;
  questionsUncertain.value = false;
  pendingQuestionPayload.value = null;
};

const resetResultsState = () => {
  resultsRequestId += 1;
  showResultsDialog.value = false;
  resultsQuiz.value = null;
  results.value = [];
  loadingResults.value = false;
  resultsLoadError.value = "";
};

const hasCreateDraft = () =>
  showCreateDialog.value &&
  JSON.stringify(createForm.value) !== JSON.stringify(emptyCreateForm());

const hasQuestionDraft = () =>
  showDetailDialog.value &&
  (questionsUncertain.value ||
    (!detailLoading.value &&
      Boolean(questionsBaseline.value) &&
      JSON.stringify(editQuestions.value) !== questionsBaseline.value));

const mayLeaveDrafts = async () => {
  if (!hasCreateDraft() && !hasQuestionDraft()) return true;
  const epoch = courseEpoch;
  return (
    (await confirmAction(t("teach.resourcePreparation.discardDraft"))) &&
    !disposed &&
    epoch === courseEpoch
  );
};

onBeforeRouteLeave(mayLeaveDrafts);

const handleCourseChange = async () => {
  const selectionId = ++courseSelectionId;
  const requestedId = selectedCourseId.value;
  const confirmed = await mayLeaveDrafts();
  if (disposed || selectionId !== courseSelectionId) return;
  if (!confirmed) {
    selectedCourseId.value = acceptedCourseId.value;
    return;
  }
  selectedCourseId.value = requestedId;
  acceptedCourseId.value = requestedId;
  courseEpoch += 1;
  courseRequestId += 1;
  showCreateDialog.value = false;
  resetDetailState();
  resetResultsState();
  quizzes.value = [];
  listLoadError.value = "";
  loading.value = false;
  if (selectedCourseId.value) loadQuizzes(selectedCourseId.value);
};

const loadQuizzes = async (courseId = selectedCourseId.value) => {
  const targetCourseId = courseId;
  if (!targetCourseId) {
    quizzes.value = [];
    listLoadError.value = "";
    loading.value = false;
    return;
  }
  const epoch = courseEpoch;
  const requestId = ++courseRequestId;
  loading.value = true;
  listLoadError.value = "";
  try {
    const { data } = await http.get(`/api/quizzes/course/${targetCourseId}`, {
      silentHttpError: true,
    });
    if (
      requestId === courseRequestId &&
      isCurrentCourse(targetCourseId, epoch)
    ) {
      listLoadError.value = "";
      quizzes.value = Array.isArray(data?.data) ? data.data : [];
    }
  } catch (e) {
    console.warn("[TeachQuiz] quizzes load failed", e);
    if (
      requestId === courseRequestId &&
      isCurrentCourse(targetCourseId, epoch)
    ) {
      quizzes.value = [];
      listLoadError.value =
        e.response?.data?.msg || t("teachQuizPage.messages.listLoadFailed");
    }
  } finally {
    if (
      requestId === courseRequestId &&
      isCurrentCourse(targetCourseId, epoch)
    ) {
      loading.value = false;
    }
  }
};

const retryList = () => {
  if (selectedCourseId.value) loadQuizzes(selectedCourseId.value);
};

const createQuiz = async () => {
  if (creating.value || createUncertain.value) return;
  const courseId = selectedCourseId.value;
  if (!courseId)
    return notify.warning(t("teachQuizPage.messages.selectCourseFirst"));
  if (!createForm.value.title)
    return notify.warning(t("teachQuizPage.messages.titleRequired"));
  const epoch = courseEpoch;
  const token = ++createToken;
  creating.value = true;
  let acknowledged = false;
  try {
    const payload = { ...createForm.value, courseId };
    const reply = await http.post("/api/quizzes", payload, {
      silentHttpError: true,
    });
    acknowledged = true;
    if (isCurrentCourse(courseId, epoch) && token === createToken) {
      const targetId = Number(reply?.data?.data?.id);
      if (!Number.isSafeInteger(targetId) || targetId <= 0)
        throw new Error("Unconfirmed quiz identity");
      const { data } = await http.get(`/api/quizzes/${targetId}`, {
        silentHttpError: true,
      });
      if (!isCurrentCourse(courseId, epoch) || token !== createToken) return;
      const saved = data?.data?.quiz;
      if (
        !saved ||
        Number(saved.id) !== targetId ||
        Number(saved.courseId) !== Number(courseId) ||
        saved.title !== payload.title ||
        (saved.description || "") !== (payload.description || "") ||
        Number(saved.durationMinutes) !== payload.durationMinutes ||
        saved.shuffleQuestions !== payload.shuffleQuestions ||
        saved.status !== "DRAFT"
      )
        throw new Error("Quiz readback unconfirmed");
      notify.success(t("teachQuizPage.messages.created"));
      showCreateDialog.value = false;
      createForm.value = {
        title: "",
        description: "",
        durationMinutes: 30,
        shuffleQuestions: false,
      };
      await loadQuizzes(courseId);
    }
  } catch (e) {
    if (
      !disposed &&
      token === createToken &&
      (acknowledged ||
        !e?.response ||
        Number(e.response.status) >= 500 ||
        Number(e.response.data?.code) >= 500)
    ) {
      createUncertain.value = true;
      if (isCurrentCourse(courseId, epoch)) {
        notify.warning(t("teach.assessmentWorkflow.unknownWrite"));
        await loadQuizzes(courseId);
      }
      return;
    }
    if (isCurrentCourse(courseId, epoch) && token === createToken) {
      notify.error(
        e.response?.data?.msg || t("teachQuizPage.messages.createFailed"),
      );
    }
  } finally {
    if (token === createToken) creating.value = false;
  }
};

const discardCreateDraft = async () => {
  const epoch = courseEpoch;
  if (
    creating.value ||
    !(await confirmAction(t("teach.resourcePreparation.discardDraft"))) ||
    disposed ||
    epoch !== courseEpoch
  )
    return;
  createUncertain.value = false;
  showCreateDialog.value = false;
  createForm.value = {
    title: "",
    description: "",
    durationMinutes: 30,
    shuffleQuestions: false,
  };
};

const publishQuiz = async (q) => {
  const courseId = selectedCourseId.value;
  const quizId = q.id;
  if (!courseId || q.status !== "DRAFT" || isPublishing(quizId)) return;
  const epoch = courseEpoch;
  const token = beginPublishing(quizId);
  try {
    try {
      await ElMessageBox.confirm(
        t("teachQuizPage.messages.publishConfirm", { title: q.title }),
        t("teachQuizPage.messages.publishTitle"),
        {
          confirmButtonText: t("teachQuizPage.messages.publishConfirmButton"),
          cancelButtonText: t("teachQuizPage.actions.cancel"),
          type: "warning",
        },
      );
    } catch {
      return;
    }
    const current = quizzes.value.find((item) => item.id === quizId);
    if (!isCurrentCourse(courseId, epoch) || current?.status !== "DRAFT") {
      return;
    }
    try {
      await http.post(`/api/quizzes/${quizId}/publish`, undefined, {
        silentHttpError: true,
      });
      if (isCurrentCourse(courseId, epoch)) {
        notify.success(t("teachQuizPage.messages.published"));
        await loadQuizzes(courseId);
      }
    } catch (e) {
      if (isCurrentCourse(courseId, epoch)) {
        await loadQuizzes(courseId);
        if (isCurrentCourse(courseId, epoch)) {
          notify.error(
            e.response?.data?.msg || t("teachQuizPage.messages.publishFailed"),
          );
        }
      }
    }
  } finally {
    finishPublishing(quizId, token);
  }
};

const openDetail = async (q) => {
  const courseId = selectedCourseId.value;
  const epoch = courseEpoch;
  const quizId = q.id;
  const requestId = ++detailRequestId;
  detailQuiz.value = q;
  detailCourseId.value = courseId;
  editQuestions.value = [];
  detailLoadError.value = "";
  detailLoading.value = true;
  showDetailDialog.value = true;
  try {
    const { data } = await http.get(`/api/quizzes/${quizId}`, {
      silentHttpError: true,
    });
    if (
      requestId !== detailRequestId ||
      !isCurrentCourse(courseId, epoch) ||
      !isSameDetailTarget(courseId, quizId)
    ) {
      return;
    }
    const qs = Array.isArray(data?.data?.questions) ? data.data.questions : [];
    editQuestions.value = qs.map((qq) => ({
      id: qq.id,
      type: qq.type || "SINGLE",
      content: qq.content || "",
      options: parseJson(qq.options, []),
      answer: parseAnswer(qq.type, qq.answer),
      score: qq.score || 10,
    }));
    questionsBaseline.value = JSON.stringify(editQuestions.value);
  } catch (e) {
    if (
      requestId === detailRequestId &&
      isCurrentCourse(courseId, epoch) &&
      isSameDetailTarget(courseId, quizId)
    ) {
      const message =
        e.response?.data?.msg || t("teachQuizPage.messages.detailLoadFailed");
      editQuestions.value = [];
      detailLoadError.value = message;
      notify.error(message);
    }
  } finally {
    if (
      requestId === detailRequestId &&
      isCurrentCourse(courseId, epoch) &&
      isSameDetailTarget(courseId, quizId)
    ) {
      detailLoading.value = false;
    }
  }
};

const retryDetail = () => {
  if (
    detailQuiz.value &&
    detailCourseId.value &&
    isSameCourse(detailCourseId.value)
  ) {
    openDetail(detailQuiz.value);
  }
};

const closeDetailDialog = async () => {
  if (saving.value) return;
  if (!(await mayLeaveDrafts())) return;
  resetDetailState();
};

const handleDetailBeforeClose = async (done) => {
  if (saving.value) return;
  if (!(await mayLeaveDrafts())) return;
  resetDetailState();
  done();
};

const addQuestion = () => {
  editQuestions.value.push({
    type: "SINGLE",
    content: "",
    options: ["", ""],
    answer: "A",
    score: 10,
  });
};

const normalizeQuestionAnswer = (q) => {
  if (q.type === "MULTI") {
    q.answer = Array.isArray(q.answer) ? q.answer : [q.answer || "A"];
    return;
  }
  if (q.type === "SINGLE") {
    q.answer = Array.isArray(q.answer) ? q.answer[0] || "A" : q.answer || "A";
    return;
  }
  q.answer = Array.isArray(q.answer) ? q.answer.join("、") : q.answer || "";
};

const canonicalQuestion = (q) => ({
  type: q.type,
  content: q.content,
  options:
    q.type === "SHORT"
      ? null
      : typeof q.options === "string"
        ? parseJson(q.options, null)
        : q.options,
  answer:
    typeof q.answer === "string" ? parseJson(q.answer, q.answer) : q.answer,
  score: Number(q.score),
});

const refreshQuestionOutcome = async () => {
  if (
    !questionsUncertain.value ||
    !pendingQuestionPayload.value ||
    !detailQuiz.value?.id
  )
    return;
  const quizId = detailQuiz.value.id,
    courseId = detailCourseId.value,
    requestId = detailRequestId,
    epoch = courseEpoch;
  try {
    const { data } = await http.get(`/api/quizzes/${quizId}`, {
      silentHttpError: true,
    });
    if (
      requestId !== detailRequestId ||
      !isCurrentCourse(courseId, epoch) ||
      !isSameDetailTarget(courseId, quizId)
    )
      return;
    if (
      Array.isArray(data?.data?.questions) &&
      JSON.stringify(data.data.questions.map(canonicalQuestion)) ===
        JSON.stringify(pendingQuestionPayload.value.map(canonicalQuestion))
    ) {
      notify.success(t("teachQuizPage.messages.questionsSaved"));
      resetDetailState();
      await loadQuizzes(courseId);
    }
  } catch {
    /* Keep the immutable draft and unknown state for another read attempt. */
  }
};

const saveQuestions = async () => {
  if (!canSaveDetail.value) return;
  const quizId = detailQuiz.value.id;
  const courseId = detailCourseId.value;
  const epoch = courseEpoch;
  const requestId = detailRequestId;
  const payload = editQuestions.value.map((q) => ({
    type: q.type,
    content: q.content,
    options: q.type !== "SHORT" ? [...q.options] : null,
    answer:
      q.type === "MULTI"
        ? JSON.stringify([...q.answer])
        : JSON.stringify(q.answer),
    score: q.score,
  }));
  saving.value = true;
  let acknowledged = false;
  try {
    await http.post(`/api/quizzes/${quizId}/questions`, payload, {
      silentHttpError: true,
    });
    acknowledged = true;
    if (
      requestId === detailRequestId &&
      isCurrentCourse(courseId, epoch) &&
      isSameDetailTarget(courseId, quizId)
    ) {
      const { data } = await http.get(`/api/quizzes/${quizId}`, {
        silentHttpError: true,
      });
      if (
        requestId !== detailRequestId ||
        !isCurrentCourse(courseId, epoch) ||
        !isSameDetailTarget(courseId, quizId)
      )
        return;

      if (
        !Array.isArray(data?.data?.questions) ||
        JSON.stringify(data.data.questions.map(canonicalQuestion)) !==
          JSON.stringify(payload.map(canonicalQuestion))
      )
        throw new Error("Question readback unconfirmed");
      notify.success(t("teachQuizPage.messages.questionsSaved"));
      resetDetailState();
      await loadQuizzes(courseId);
    }
  } catch (e) {
    if (
      requestId === detailRequestId &&
      isCurrentCourse(courseId, epoch) &&
      isSameDetailTarget(courseId, quizId)
    ) {
      if (
        acknowledged ||
        !e?.response ||
        Number(e.response.status) >= 500 ||
        Number(e.response.data?.code) >= 500
      ) {
        questionsUncertain.value = true;
        pendingQuestionPayload.value = payload;
        await refreshQuestionOutcome();
        if (!questionsUncertain.value) return;
        notify.warning(t("teach.assessmentWorkflow.unknownWrite"));
        return;
      }
      notify.error(
        e.response?.data?.msg || t("teachQuizPage.messages.saveFailed"),
      );
    }
  } finally {
    if (
      requestId === detailRequestId &&
      isCurrentCourse(courseId, epoch) &&
      isSameDetailTarget(courseId, quizId)
    ) {
      saving.value = false;
    }
  }
};

const viewResults = async (q) => {
  const quizId = q.id;
  const requestId = ++resultsRequestId;
  resultsQuiz.value = q;
  showResultsDialog.value = true;
  loadingResults.value = true;
  resultsLoadError.value = "";
  results.value = [];
  try {
    const { data } = await http.get(`/api/quizzes/${quizId}/results`, {
      silentHttpError: true,
    });
    if (requestId === resultsRequestId && isSameResultsTarget(quizId)) {
      results.value = Array.isArray(data?.data) ? data.data : [];
    }
  } catch (e) {
    if (requestId === resultsRequestId && isSameResultsTarget(quizId)) {
      resultsLoadError.value =
        e.response?.data?.msg || t("teachQuizPage.messages.resultsFailed");
    }
  } finally {
    if (requestId === resultsRequestId && isSameResultsTarget(quizId)) {
      loadingResults.value = false;
    }
  }
};

const retryResults = () => {
  if (resultsQuiz.value) viewResults(resultsQuiz.value);
};

const parseJson = (str, fallback) => {
  if (!str) return fallback;
  try {
    return JSON.parse(str);
  } catch {
    return fallback;
  }
};

const parseAnswer = (type, str) => {
  if (!str) return type === "MULTI" ? [] : "A";
  try {
    const v = JSON.parse(str);
    if (type === "MULTI") return Array.isArray(v) ? v : [v];
    return String(v);
  } catch {
    return type === "MULTI" ? [] : "A";
  }
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.profile?.role,
    () => auth.isAuthenticated,
  ],
  () => {
    teachingRequestId += 1;
    courseEpoch += 1;
    courseRequestId += 1;
    createToken += 1;
    courseSelectionId += 1;
    publishingTokens.value = new Map();
    courses.value = [];
    coursesLoading.value = false;
    coursesError.value = "";
    selectedCourseId.value = "";
    acceptedCourseId.value = "";
    quizzes.value = [];
    loading.value = false;
    listLoadError.value = "";
    showCreateDialog.value = false;
    creating.value = false;
    createUncertain.value = false;
    createForm.value = {
      title: "",
      description: "",
      durationMinutes: 30,
      shuffleQuestions: false,
    };
    resetDetailState();
    resetResultsState();
    void loadTeachingCourses();
  },
  { flush: "sync" },
);

  return {
    t,
    auth,
    courses,
    coursesLoading,
    coursesError,
    selectedCourseId,
    acceptedCourseId,
    quizzes,
    loading,
    listLoadError,
    showCreateDialog,
    creating,
    createUncertain,
    createForm,
    emptyCreateForm,
    mayDiscardCreate,
    closeCreateDialog,
    beforeCloseCreate,
    showDetailDialog,
    detailQuiz,
    detailCourseId,
    editQuestions,
    questionsBaseline,
    saving,
    questionsUncertain,
    pendingQuestionPayload,
    detailLoading,
    detailLoadError,
    showResultsDialog,
    resultsQuiz,
    results,
    loadingResults,
    resultsLoadError,
    publishingTokens,
    disposed,
    teachingRequestId,
    courseRequestId,
    courseEpoch,
    detailRequestId,
    resultsRequestId,
    createToken,
    publishToken,
    courseSelectionId,
    formatDate,
    statusLabel,
    statusClass,
    loadTeachingCourses,
    isSameCourse,
    isCurrentCourse,
    isSameDetailTarget,
    isSameResultsTarget,
    isPublishing,
    beginPublishing,
    finishPublishing,
    canSaveDetail,
    resetDetailState,
    resetResultsState,
    hasCreateDraft,
    hasQuestionDraft,
    mayLeaveDrafts,
    handleCourseChange,
    loadQuizzes,
    retryList,
    createQuiz,
    discardCreateDraft,
    publishQuiz,
    openDetail,
    retryDetail,
    closeDetailDialog,
    handleDetailBeforeClose,
    addQuestion,
    normalizeQuestionAnswer,
    canonicalQuestion,
    refreshQuestionOutcome,
    saveQuestions,
    viewResults,
    retryResults,
    parseJson,
    parseAnswer,
  };
}
