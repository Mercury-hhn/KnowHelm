import { computed, nextTick, onBeforeUnmount, watch, reactive, ref } from "vue";
import {
  useRouter,
  useRoute,
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
} from "vue-router";
import { useAuthStore } from "@/store/auth";
import { useI18n } from "vue-i18n";
import { ElMessageBox } from "element-plus";
import http from "@/api/http";
import { formatSimpleRichText } from "@/utils/safeHtml";
import { buildEvidenceNavigationTarget } from "@/utils/evidenceNavigation";
import notify from "@/utils/notify";

export const WRONGQUESTIONS_CONTEXT_KEY = Symbol("WrongQuestionsContext");

export function useWrongQuestions() {
const { t, locale } = useI18n();

const router = useRouter();

const route = useRoute();

const auth = useAuthStore();

const positiveId = (value) =>
  /^\d+$/.test(String(value ?? "")) && BigInt(value) > 0n
    ? String(value)
    : null;

const requestedCourseId = computed(() => positiveId(route.query.courseId));

const loading = ref(false);

const loadError = ref("");

const pending = reactive(new Set());

const uncertainWrites = reactive(new Set());

const createUncertain = ref(false);

const createAttempt = ref(null);

let epoch = 0;

let loadVersion = 0;

let disposed = false;

const active = (scope) => !disposed && scope === epoch && auth.isAuthenticated;

const validQuestion = (question) => Boolean(positiveId(question?.id));

const isPending = (question) =>
  pending.has(question?.id) || uncertainWrites.has(question?.id);

const unknownWrite = (err) =>
  !err?.response ||
  Number(err.response.status) >= 500 ||
  Number(err.response.data?.code) >= 500;

const canWrite = (question) =>
  auth.isAuthenticated && validQuestion(question) && !isPending(question);

const courses = ref([]);

const questions = ref([]);

const stats = computed(() => {
  if (loading.value || loadError.value || !auth.isAuthenticated)
    return { total: null, mastered: null, unmastered: null, masteryRate: null };
  const total = questions.value.length;
  const known = questions.value.every((q) => typeof q.mastered === "boolean");
  const mastered = known
    ? questions.value.filter((q) => q.mastered).length
    : null;
  return {
    total,
    mastered,
    unmastered: known ? total - mastered : null,
    masteryRate: known
      ? total
        ? Math.round((mastered / total) * 100)
        : 0
      : null,
  };
});

const filter = ref("all");

const explaining = ref(null);

const generatingSimilar = ref(null);

const similarQuestions = ref({});

const showCreateDialog = ref(false);

const creating = ref(false);

const createForm = reactive({
  courseId: null,
  assignmentId: null,
  questionContent: "",
  correctAnswer: "",
  userAnswer: "",
});

const reviewMode = ref(false);

const reviewQuestions = ref([]);

const currentReviewIndex = ref(0);

const showAnswer = ref(false);

const reviewDialogRef = ref(null);

const reviewCloseRef = ref(null);

const reviewQuestionRef = ref(null);

const reviewOpenerRef = ref(null);

let reviewBodyOverflow = "";

const filteredQuestions = computed(() => {
  if (filter.value === "mastered") {
    return questions.value.filter((q) => q.mastered);
  }
  if (filter.value === "unmastered") {
    return questions.value.filter((q) => q.mastered === false);
  }
  return questions.value;
});

const currentReviewQuestion = computed(
  () => reviewQuestions.value[currentReviewIndex.value] || null,
);

const currentCourseId = computed(
  () =>
    requestedCourseId.value ||
    currentReviewQuestion.value?.courseId ||
    createForm.courseId ||
    questions.value.find((q) => q.courseId)?.courseId ||
    null,
);

const currentCourse = computed(
  () =>
    courses.value.find(
      (item) => Number(item.id) === Number(currentCourseId.value),
    ) || null,
);

const currentCourseName = computed(() => {
  if (currentCourse.value?.title) {
    return currentCourse.value.title;
  }
  if (currentCourseId.value) {
    return t("wrongQuestionsPage.courseContext.fallbackCourse", {
      id: currentCourseId.value,
    });
  }
  return t("common.unset");
});

const currentCourseDetailTo = computed(() =>
  currentCourseId.value ? `/course/${currentCourseId.value}` : "/courses",
);

const currentCoursePathTo = computed(() =>
  currentCourseId.value
    ? {
        path: "/learning-path",
        query: { courseId: String(currentCourseId.value) },
      }
    : "/learning-path",
);

const currentCourseHint = computed(() => {
  if (stats.value.total == null) return "--";
  const pending = toSafeNumber(stats.value.unmastered);
  const mastered = toSafeNumber(stats.value.mastered);
  const total = toSafeNumber(stats.value.total);
  return `${t("wrongQuestionsPage.courseContext.pending", { count: pending })} · ${t("wrongQuestionsPage.courseContext.mastered", { count: mastered, total })}`;
});

const emptyTitle = computed(() => {
  if (filter.value === "all") return t("wrongQuestionsPage.empty.allTitle");
  if (filter.value === "mastered")
    return t("wrongQuestionsPage.empty.masteredTitle");
  return t("wrongQuestionsPage.empty.unmasteredTitle");
});

const emptyDescription = computed(() => {
  if (filter.value === "all")
    return t("wrongQuestionsPage.empty.allDescription");
  return t("wrongQuestionsPage.empty.defaultDescription");
});

const summaryHints = computed(() => {
  return {
    total: (count) => t("wrongQuestionsPage.statsHints.total", { count }),
    unmastered: (count) =>
      t("wrongQuestionsPage.statsHints.unmastered", { count }),
    mastered: (count) => t("wrongQuestionsPage.statsHints.mastered", { count }),
    rate: () => t("wrongQuestionsPage.statsHints.rate"),
  };
});

const summaryRailItems = computed(() => [
  {
    label: t("wrongQuestionsPage.stats.total"),
    value: stats.value.total ?? "--",
    hint:
      stats.value.total == null
        ? "--"
        : summaryHints.value.total(stats.value.total),
    tone: "accent",
  },
  {
    label: t("wrongQuestionsPage.stats.unmastered"),
    value: stats.value.unmastered ?? "--",
    hint:
      stats.value.unmastered == null
        ? "--"
        : summaryHints.value.unmastered(stats.value.unmastered),
    tone: "warning",
  },
  {
    label: t("wrongQuestionsPage.stats.mastered"),
    value: stats.value.mastered ?? "--",
    hint:
      stats.value.mastered == null
        ? "--"
        : summaryHints.value.mastered(stats.value.mastered),
    tone: "success",
  },
  {
    label: t("wrongQuestionsPage.stats.masteryRate"),
    value:
      stats.value.masteryRate == null ? "--" : `${stats.value.masteryRate}%`,
    hint: summaryHints.value.rate(),
    tone: "accent",
  },
]);

const toSafeNumber = (value, fallback = 0) => {
  const number = Number(value);
  return Number.isFinite(number) && number >= 0 ? number : fallback;
};

const firstText = (...values) => {
  const found = values.find(
    (value) => value != null && String(value).trim() !== "",
  );
  return found == null ? "" : String(found).trim();
};

const extractList = (payload) => {
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload?.records)) return payload.records;
  if (Array.isArray(payload?.items)) return payload.items;
  if (Array.isArray(payload?.list)) return payload.list;
  return [];
};

const normalizeWrongQuestion = (question = {}) => ({
  ...question,
  id: positiveId(question.id),
  questionContent: firstText(
    question.questionContent,
    question.content,
    question.title,
    question.stem,
    t("wrongQuestionsPage.card.missingQuestion"),
  ),
  userAnswer: firstText(
    question.userAnswer,
    question.studentAnswer,
    question.answer,
  ),
  correctAnswer: firstText(
    question.correctAnswer,
    question.referenceAnswer,
    question.standardAnswer,
  ),
  reviewCount: toSafeNumber(question.reviewCount),
  mastered: typeof question.mastered === "boolean" ? question.mastered : null,
});

const getQuestionContent = (question) =>
  firstText(
    question?.questionContent,
    question?.content,
    question?.title,
    question?.stem,
    t("wrongQuestionsPage.card.missingQuestion"),
  );

const getAnswerText = (value, fallbackKey) =>
  firstText(value, t(`wrongQuestionsPage.card.${fallbackKey}`));

const loadQuestions = async () => {
  const scope = epoch;
  const version = ++loadVersion;
  if (!active(scope)) return;
  loading.value = true;
  loadError.value = "";
  try {
    const { data } = await http.get("/api/learn/wrong-questions", {
      params: requestedCourseId.value
        ? { courseId: requestedCourseId.value }
        : {},
      silentHttpError: true,
    });
    if (!active(scope) || version !== loadVersion) return;
    if (!Array.isArray(data.data)) throw new Error("Invalid question list");
    const normalized = data.data.map(normalizeWrongQuestion);
    if (normalized.some((q) => !validQuestion(q)))
      throw new Error("Invalid question ID");
    if (createUncertain.value && createAttempt.value) {
      // Creation deduplicates content across the account, so reconcile against
      // the authorized full list even when the page is filtered to a course.
      const reconciliation = await http.get("/api/learn/wrong-questions", {
        params: {},
        silentHttpError: true,
      });
      if (!active(scope) || version !== loadVersion) return;
      if (
        !Array.isArray(reconciliation.data.data) ||
        reconciliation.data.data.some((q) => !validQuestion(q))
      )
        throw new Error("Invalid reconciliation list");
      const saved = reconciliation.data.data.find(
        (q) => q.questionContent === createAttempt.value.questionContent,
      );
      if (
        saved &&
        (saved.userAnswer ?? "") === (createAttempt.value.userAnswer ?? "") &&
        saved.mastered === false
      ) {
        // A matching saved entity confirms the prior attempt; do not resend it.
        if (
          createForm.questionContent.trim() ===
          createAttempt.value.questionContent
        ) {
          resetCreateForm();
          showCreateDialog.value = false;
        }
        createUncertain.value = false;
        createAttempt.value = null;
      } else if (!saved) {
        createUncertain.value = false;
        createAttempt.value = null;
      }
    }
    questions.value = normalized;
    reviewQuestions.value = reviewQuestions.value.map(
      (q) => normalized.find((item) => item.id === q.id) || q,
    );
    uncertainWrites.clear();
    return true;
  } catch (err) {
    if (!active(scope) || version !== loadVersion) return;
    questions.value = [];
    loadError.value =
      err?.response?.status === 403
        ? t("wrongQuestionsPage.messages.forbidden", "无权访问错题（403）")
        : t("wrongQuestionsPage.messages.loadFailed", "错题加载失败，请重试");
  } finally {
    if (active(scope) && version === loadVersion) loading.value = false;
  }
};

const loadCourseOptions = async () => {
  const scope = epoch;
  try {
    const { data } = await http.get("/api/enrollments", {
      silentHttpError: true,
    });
    if (active(scope)) courses.value = extractList(data.data);
  } catch {
    if (active(scope)) courses.value = [];
  }
};

const explainQuestion = async (question) => {
  if (!canWrite(question) || explaining.value != null) return;
  const scope = epoch;
  explaining.value = question.id;
  try {
    const { data } = await http.post(
      `/api/learn/wrong-questions/${question.id}/explain`,
    );
    if (!active(scope)) return;
    const payload = data.data || {};
    question.explanation = payload.explanation;
    question.evidence = Array.isArray(payload.evidence) ? payload.evidence : [];
  } catch (err) {
    if (!active(scope)) return;
    if (unknownWrite(err)) uncertainWrites.add(question.id);
    notify.error(
      unknownWrite(err)
        ? t("wrongQuestionsPage.messages.saveUnknown")
        : err?.response?.data?.msg || t("wrongQuestionsPage.messages.aiFailed"),
    );
  } finally {
    if (active(scope)) explaining.value = null;
  }
};

const questionEvidence = (question) => {
  if (Array.isArray(question?.evidence)) {
    return question.evidence;
  }
  if (Array.isArray(question?.sources)) {
    return question.sources;
  }
  return [];
};

const openEvidence = (item, question) => {
  const courseId =
    item?.courseId || question?.courseId || currentCourseId.value;
  const target = buildEvidenceNavigationTarget(item, courseId);
  if (target) {
    router.push(target);
    return;
  }
  notify.warning(t("wrongQuestionsPage.card.evidenceInvalid"));
};

const toggleMastered = async (question, intendedMastery) => {
  if (!canWrite(question) || typeof question.mastered !== "boolean")
    return false;
  const scope = epoch;
  const mastered =
    typeof intendedMastery === "boolean" ? intendedMastery : !question.mastered;
  if (question.mastered === mastered) return true;
  pending.add(question.id);
  try {
    await http.put(`/api/learn/wrong-questions/${question.id}`, { mastered });
    if (!active(scope)) return false;
    const refreshed = await loadQuestions();
    if (!active(scope)) return false;
    if (
      !refreshed ||
      questions.value.find((q) => q.id === question.id)?.mastered !== mastered
    ) {
      uncertainWrites.add(question.id);
      return false;
    }
    return true;
  } catch (err) {
    if (active(scope)) {
      if (unknownWrite(err)) uncertainWrites.add(question.id);
      notify.error(
        unknownWrite(err)
          ? t("wrongQuestionsPage.messages.saveUnknown")
          : err?.response?.data?.msg ||
              t("wrongQuestionsPage.messages.updateFailed"),
      );
    }
    return false;
  } finally {
    if (active(scope)) pending.delete(question.id);
  }
};

const deleteQuestion = async (question) => {
  if (!canWrite(question)) return;
  const scope = epoch;
  pending.add(question.id);
  try {
    await ElMessageBox.confirm(
      t("wrongQuestionsPage.messages.deleteConfirm"),
      t("wrongQuestionsPage.actions.delete"),
      {
        confirmButtonText: t("wrongQuestionsPage.actions.delete"),
        cancelButtonText: t("wrongQuestionsPage.dialog.cancel"),
        type: "warning",
      },
    );
    if (!active(scope)) return;
    await http.delete(`/api/learn/wrong-questions/${question.id}`);
    if (!active(scope)) return;
    const refreshed = await loadQuestions();
    if (
      active(scope) &&
      (!refreshed || questions.value.some((q) => q.id === question.id))
    )
      uncertainWrites.add(question.id);
  } catch (err) {
    if (active(scope) && err !== "cancel" && err !== "close") {
      if (unknownWrite(err)) uncertainWrites.add(question.id);
      notify.error(
        unknownWrite(err)
          ? t("wrongQuestionsPage.messages.saveUnknown")
          : err?.response?.data?.msg ||
              t("wrongQuestionsPage.messages.deleteFailed"),
      );
    }
  } finally {
    if (active(scope)) pending.delete(question.id);
  }
};

const getReviewFocusableElements = () =>
  Array.from(
    reviewDialogRef.value?.querySelectorAll(
      'button:not([disabled]), a[href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])',
    ) || [],
  ).filter((element) => element.getClientRects().length > 0);

const lockReviewScroll = () => {
  reviewBodyOverflow = document.body.style.overflow;
  document.body.style.overflow = "hidden";
};

const unlockReviewScroll = () => {
  document.body.style.overflow = reviewBodyOverflow;
  reviewBodyOverflow = "";
};

const closeReview = async () => {
  if (!reviewMode.value) return;
  const opener = reviewOpenerRef.value;
  reviewMode.value = false;
  showAnswer.value = false;
  unlockReviewScroll();
  await nextTick();
  if (opener?.isConnected) opener.focus();
  reviewOpenerRef.value = null;
};

const handleReviewKeydown = (event) => {
  if (event.key === "Escape") {
    event.preventDefault();
    void closeReview();
    return;
  }
  if (event.key !== "Tab") return;
  const focusable = getReviewFocusableElements();
  if (!focusable.length) {
    event.preventDefault();
    reviewDialogRef.value?.focus();
    return;
  }
  const first = focusable[0];
  const last = focusable[focusable.length - 1];
  if (event.shiftKey && document.activeElement === first) {
    event.preventDefault();
    last.focus();
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault();
    first.focus();
  }
};

const revealReviewAnswer = async () => {
  showAnswer.value = true;
  await nextTick();
  getReviewFocusableElements()
    .find((element) => element.closest(".review-actions"))
    ?.focus();
};

const startReview = async () => {
  if (
    loading.value ||
    loadError.value ||
    reviewMode.value ||
    !auth.isAuthenticated
  )
    return;
  reviewOpenerRef.value =
    document.activeElement instanceof window.HTMLElement
      ? document.activeElement
      : null;
  reviewQuestions.value = questions.value.filter((q) => q.mastered === false);
  if (!reviewQuestions.value.length) return;
  const scope = epoch;
  currentReviewIndex.value = 0;
  showAnswer.value = false;
  reviewMode.value = true;
  await nextTick();
  if (!active(scope) || !reviewMode.value) return;
  lockReviewScroll();
  reviewCloseRef.value?.focus();
};

const resetCreateForm = () => {
  createForm.courseId = null;
  createForm.assignmentId = null;
  createForm.questionContent = "";
  createForm.correctAnswer = "";
  createForm.userAnswer = "";
};

const createQuestion = async () => {
  if (creating.value || createUncertain.value || !auth.isAuthenticated) return;
  if (
    !positiveId(createForm.courseId) ||
    (createForm.assignmentId && !positiveId(createForm.assignmentId)) ||
    !String(createForm.questionContent).trim()
  ) {
    notify.warning(t("wrongQuestionsPage.messages.validation"));
    return;
  }
  const scope = epoch;
  creating.value = true;
  const payload = {
    courseId: positiveId(createForm.courseId),
    assignmentId: createForm.assignmentId
      ? positiveId(createForm.assignmentId)
      : null,
    questionContent: createForm.questionContent.trim(),
    correctAnswer: createForm.correctAnswer?.trim() || null,
    userAnswer: createForm.userAnswer?.trim() || null,
  };
  createAttempt.value = payload;
  try {
    const { data } = await http.post("/api/learn/wrong-questions", payload);
    if (!active(scope)) return;
    if (!validQuestion(data.data)) {
      createUncertain.value = true;
      throw new Error("Invalid saved question");
    }
    const saved = normalizeWrongQuestion(data.data);
    questions.value = questions.value.filter((q) => q.id !== saved.id);
    if (
      !requestedCourseId.value ||
      String(saved.courseId) === requestedCourseId.value
    )
      questions.value.unshift(saved);
    showCreateDialog.value = false;
    createAttempt.value = null;
    resetCreateForm();
    notify.success(t("wrongQuestionsPage.messages.created"));
  } catch (err) {
    if (!active(scope)) return;
    if (unknownWrite(err)) createUncertain.value = true;
    notify.error(
      createUncertain.value
        ? t(
            "wrongQuestionsPage.messages.saveUnknown",
            "保存结果未知，请核对列表后再操作",
          )
        : err?.response?.data?.msg ||
            t("wrongQuestionsPage.messages.createFailed"),
    );
  } finally {
    if (active(scope)) creating.value = false;
  }
};

const generateSimilar = async (question) => {
  if (!canWrite(question) || generatingSimilar.value != null) return;
  const scope = epoch;
  generatingSimilar.value = question.id;
  try {
    const { data } = await http.post(
      `/api/learn/wrong-questions/${question.id}/generate-similar`,
    );
    if (!active(scope)) return;
    similarQuestions.value[question.id] = data.data || data;
  } catch (err) {
    if (!active(scope)) return;
    notify.error(
      err?.response?.data?.msg ||
        t("wrongQuestionsPage.messages.similarFailed"),
    );
  } finally {
    if (active(scope)) generatingSimilar.value = null;
  }
};

const markMasteredInReview = async () => {
  const question = currentReviewQuestion.value;
  if (question) {
    if (await toggleMastered(question, true)) nextReviewQuestion();
    else if (reviewMode.value) {
      await nextTick();
      reviewDialogRef.value?.focus();
    }
  }
};

const nextReviewQuestion = () => {
  showAnswer.value = false;
  if (currentReviewIndex.value < reviewQuestions.value.length - 1) {
    currentReviewIndex.value++;
    void nextTick(() => reviewQuestionRef.value?.focus());
  } else {
    void closeReview();
    loadQuestions();
  }
};

const formatDate = (dateStr) => {
  if (!dateStr) return "--";
  const date = new Date(dateStr);
  if (!Number.isFinite(date.getTime())) return "--";
  return date.toLocaleDateString(locale.value === "zh-CN" ? "zh-CN" : "en-US", {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
};

const formatExplanation = (text) => {
  return formatSimpleRichText(text);
};

const hasDraft = computed(() =>
  Object.values(createForm).some(
    (value) => value != null && String(value).trim() !== "",
  ),
);

const allowLeave = () =>
  !creating.value &&
  (!hasDraft.value ||
    window.confirm(t("wrongQuestionsPage.messages.discardDraft")));

onBeforeRouteLeave(allowLeave);

onBeforeRouteUpdate(allowLeave);

const beforeUnload = (event) => {
  if (hasDraft.value || creating.value) {
    event.preventDefault();
    event.returnValue = "";
  }
};

window.addEventListener("beforeunload", beforeUnload);

watch(
  () => [
    auth.accountRevision,
    auth.profile?.id,
    auth.isAuthenticated,
    requestedCourseId.value,
  ],
  () => {
    epoch++;
    loadVersion++;
    if (reviewMode.value) {
      reviewMode.value = false;
      unlockReviewScroll();
    }
    questions.value = [];
    courses.value = [];
    reviewQuestions.value = [];
    similarQuestions.value = {};
    pending.clear();
    uncertainWrites.clear();
    explaining.value = null;
    generatingSimilar.value = null;
    creating.value = false;
    createUncertain.value = false;
    createAttempt.value = null;
    showCreateDialog.value = false;
    resetCreateForm();
    loading.value = false;
    loadError.value = "";
    if (auth.isAuthenticated) {
      void loadQuestions();
      void loadCourseOptions();
    }
  },
  { immediate: true, flush: "sync" },
);

onBeforeUnmount(() => {
  disposed = true;
  epoch++;
  window.removeEventListener("beforeunload", beforeUnload);
  if (reviewMode.value) unlockReviewScroll();
});

  return {
    t,
    locale,
    router,
    route,
    auth,
    positiveId,
    requestedCourseId,
    loading,
    loadError,
    pending,
    uncertainWrites,
    createUncertain,
    createAttempt,
    epoch,
    loadVersion,
    disposed,
    active,
    validQuestion,
    isPending,
    unknownWrite,
    canWrite,
    courses,
    questions,
    stats,
    filter,
    explaining,
    generatingSimilar,
    similarQuestions,
    showCreateDialog,
    creating,
    createForm,
    reviewMode,
    reviewQuestions,
    currentReviewIndex,
    showAnswer,
    reviewDialogRef,
    reviewCloseRef,
    reviewQuestionRef,
    reviewOpenerRef,
    reviewBodyOverflow,
    filteredQuestions,
    currentReviewQuestion,
    currentCourseId,
    currentCourse,
    currentCourseName,
    currentCourseDetailTo,
    currentCoursePathTo,
    currentCourseHint,
    emptyTitle,
    emptyDescription,
    summaryHints,
    summaryRailItems,
    toSafeNumber,
    firstText,
    extractList,
    normalizeWrongQuestion,
    getQuestionContent,
    getAnswerText,
    loadQuestions,
    loadCourseOptions,
    explainQuestion,
    questionEvidence,
    openEvidence,
    toggleMastered,
    deleteQuestion,
    getReviewFocusableElements,
    lockReviewScroll,
    unlockReviewScroll,
    closeReview,
    handleReviewKeydown,
    revealReviewAnswer,
    startReview,
    resetCreateForm,
    createQuestion,
    generateSimilar,
    markMasteredInReview,
    nextReviewQuestion,
    formatDate,
    formatExplanation,
    hasDraft,
    allowLeave,
    beforeUnload,
  };
}
