import { ref, computed, onMounted, onUnmounted, watch, nextTick } from "vue";
import { useRoute, useRouter } from "vue-router";
import { useI18n } from "vue-i18n";
import { ElMessageBox } from "element-plus";
import { CheckCircle2, Clock3 } from "lucide-vue-next";
import http from "@/api/http";
import notify from "@/utils/notify";
import { useAuthStore } from "@/store/auth";
export function useQuizAttempt() {

const auth = useAuthStore();
const route = useRoute();
const router = useRouter();
const { t } = useI18n();
const quizId = computed(() => Number(route.params.id));

const quiz = ref(null);
const questions = ref([]);
const attempt = ref(null);
const loading = ref(true);
const submitted = ref(false);
const submitUncertain = ref(false);
const submitting = ref(false);
const confirming = ref(false);
const loadError = ref("");
const pendingReview = computed(
  () => attempt.value?.status === "PENDING_REVIEW",
);
let pageEpoch = 0;
let disposed = false;
const isCurrent = (epoch, id) =>
  !disposed && epoch === pageEpoch && id === quizId.value;
const isFinished = (row) =>
  ["SUBMITTED", "PENDING_REVIEW"].includes(row?.status);

const currentIndex = ref(0);
const questionHeadingRef = ref(null);
const answers = ref({});
const hasQuestions = computed(() => questions.value.length > 0);
const currentQuestion = computed(() => questions.value[currentIndex.value]);
const parsedOptions = computed(() => {
  const q = currentQuestion.value;
  if (!q?.options) return [];
  if (Array.isArray(q.options)) return q.options;
  try {
    const parsed = JSON.parse(q.options);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
});

const timeLeft = ref(0);
let timer = null;
let warningTimer = null;

const tabSwitchWarning = ref(false);
const tabSwitchCount = ref(0);

const typeLabel = (type) =>
  ({
    SINGLE: t("quizAttempt.types.single"),
    MULTI: t("quizAttempt.types.multi"),
    SHORT: t("quizAttempt.types.short"),
  })[type] || type;
const formatTime = (secs) => {
  const m = Math.floor(secs / 60)
    .toString()
    .padStart(2, "0");
  const s = (secs % 60).toString().padStart(2, "0");
  return `${m}:${s}`;
};

const isAnswered = (q) => {
  const a = answers.value[q.id];
  if (q.type === "MULTI") return Array.isArray(a) && a.length > 0;
  return a != null && a !== "";
};

const toggleMulti = (qId, letter) => {
  if (!answers.value[qId]) answers.value[qId] = [];
  const idx = answers.value[qId].indexOf(letter);
  if (idx >= 0) answers.value[qId].splice(idx, 1);
  else answers.value[qId].push(letter);
};

const optionLetter = (index) => String.fromCharCode(65 + index);

const selectSingleOption = (questionId, optionIndex) => {
  answers.value[questionId] = optionLetter(optionIndex);
};

const handleSingleOptionKeydown = (event, optionIndex) => {
  const lastIndex = parsedOptions.value.length - 1;
  if (lastIndex < 0) return;

  let nextIndex;
  if (event.key === "ArrowRight" || event.key === "ArrowDown") {
    nextIndex = optionIndex === lastIndex ? 0 : optionIndex + 1;
  } else if (event.key === "ArrowLeft" || event.key === "ArrowUp") {
    nextIndex = optionIndex === 0 ? lastIndex : optionIndex - 1;
  } else if (event.key === "Home") {
    nextIndex = 0;
  } else if (event.key === "End") {
    nextIndex = lastIndex;
  } else {
    return;
  }

  event.preventDefault();
  selectSingleOption(currentQuestion.value.id, nextIndex);
  const radioOptions = event.currentTarget
    .closest('[role="radiogroup"]')
    ?.querySelectorAll('[role="radio"]');
  radioOptions?.[nextIndex]?.focus();
};

const selectQuestion = (index) => {
  if (
    index < 0 ||
    index >= questions.value.length ||
    index === currentIndex.value
  ) {
    return;
  }
  currentIndex.value = index;
};

const focusCurrentQuestion = async () => {
  await nextTick();
  questionHeadingRef.value?.focus();
};

const handleVisibilityChange = () => {
  if (document.hidden) {
    tabSwitchCount.value++;
    tabSwitchWarning.value = true;
    clearTimeout(warningTimer);
    warningTimer = setTimeout(() => {
      tabSwitchWarning.value = false;
    }, 4000);
  }
};

const confirmSubmit = async () => {
  if (
    submitUncertain.value ||
    submitting.value ||
    confirming.value ||
    submitted.value ||
    timeLeft.value === 0
  ) {
    return;
  }
  const epoch = pageEpoch;
  const id = quizId.value;
  confirming.value = true;
  const unanswered = questions.value.filter((q) => !isAnswered(q)).length;
  const msg =
    unanswered > 0
      ? t("quizAttempt.confirm.unanswered", { count: unanswered })
      : t("quizAttempt.confirm.ready");
  try {
    await ElMessageBox.confirm(msg, t("quizAttempt.confirm.title"), {
      confirmButtonText: t("quizAttempt.confirm.submit"),
      cancelButtonText: t("quizAttempt.confirm.continue"),
      type: "warning",
      customClass: "student-quiz-confirm",
    });
  } catch {
    return;
  } finally {
    if (isCurrent(epoch, id)) confirming.value = false;
  }
  if (isCurrent(epoch, id)) await doSubmit();
};

const doSubmit = async () => {
  if (
    submitting.value ||
    submitted.value ||
    disposed ||
    submitUncertain.value ||
    !auth.isAuthenticated
  ) {
    return;
  }

  // Immediately set submitting to prevent race conditions
  submitting.value = true;

  const epoch = pageEpoch;
  const id = quizId.value;

  // Freeze answers at submission time to prevent modification during async operation
  const payload = Object.freeze(JSON.parse(JSON.stringify(answers.value)));

  // Add timeout for stuck requests
  const controller = new globalThis.AbortController();
  const timeoutId = setTimeout(() => controller.abort(), 30000); // 30s timeout

  try {
    const { data } = await http.put(`/api/quizzes/${id}/submit`, payload, {
      signal: controller.signal,
    });
    if (!isCurrent(epoch, id)) return;
    attempt.value = data?.data;
    submitted.value = isFinished(attempt.value);
    clearInterval(timer);
    if (!submitted.value) {
      submitUncertain.value = true;
      notify.warning(t("quizAttempt.messages.submitUnknown"));
    }
  } catch (e) {
    if (!isCurrent(epoch, id)) return;

    const requestAborted =
      e?.name === "AbortError" ||
      e?.code === "ERR_CANCELED" ||
      e?.config?.signal?.aborted ||
      controller.signal.aborted;
    if (requestAborted || !e?.response || Number(e.response.status) >= 500) {
      submitUncertain.value = true;
      clearInterval(timer);
      let confirmed = false;
      try {
        // Re-read without starting an attempt or applying the current time window.
        const { data: latestData } = await http.get(
          `/api/quizzes/${id}/attempt`,
          { silentHttpError: true },
        );
        if (isCurrent(epoch, id)) {
          const latest = latestData?.data || latestData;
          attempt.value = latest;
          confirmed = isFinished(latest);
          if (confirmed) {
            submitUncertain.value = false;
            submitted.value = true;
            clearInterval(timer);
          }
        }
      } catch {
        // Keep the answer draft and show an explicit unknown result below.
      }
      if (!confirmed && isCurrent(epoch, id)) {
        notify.warning(
          t("quizAttempt.messages.submitUnknown") ||
            "提交结果未知，请刷新确认后再继续。",
        );
      }
    } else {
      notify.error(
        e.response?.data?.msg || t("quizAttempt.messages.submitFailed"),
      );
    }
  } finally {
    clearTimeout(timeoutId);
    if (isCurrent(epoch, id)) submitting.value = false;
  }
};

const getErrorMessage = (error) => {
  const status = Number(error?.response?.status || 0);
  if (status === 403) {
    return t("quizAttempt.errors.forbidden");
  }
  if (status === 404) {
    return t("quizAttempt.errors.notFound");
  }
  if (status === 400) {
    return t("quizAttempt.errors.notReady");
  }
  if (!error?.response) {
    return t("quizAttempt.errors.network");
  }
  return t("quizAttempt.errors.loadFailed");
};

const firstArray = (...values) =>
  values.find((value) => Array.isArray(value)) || [];

const normalizeQuestionType = (value) => {
  const raw = String(value || "").toUpperCase();
  if (raw.includes("MULTI")) return "MULTI";
  if (
    raw.includes("SHORT") ||
    raw.includes("TEXT") ||
    raw.includes("SUBJECTIVE")
  )
    return "SHORT";
  return "SINGLE";
};

const normalizeOptions = (value) => {
  let options = value;
  if (typeof options === "string") {
    try {
      options = JSON.parse(options);
    } catch {
      return [];
    }
  }
  if (!Array.isArray(options)) return [];
  return options
    .map(
      (option) =>
        option?.content ||
        option?.text ||
        option?.label ||
        option?.value ||
        option,
    )
    .filter((option) => option != null && String(option).trim() !== "")
    .map((option) => String(option));
};

const normalizeQuestion = (question, index) => {
  const options = normalizeOptions(
    question?.options ||
      question?.choices ||
      question?.optionList ||
      question?.answerOptions,
  );
  return {
    ...question,
    id:
      question?.id ||
      question?.questionId ||
      question?.qid ||
      `question-${index + 1}`,
    type: normalizeQuestionType(
      question?.type || question?.questionType || question?.questionTypeCode,
    ),
    content:
      question?.content ||
      question?.questionContent ||
      question?.title ||
      question?.stem ||
      t("quizAttempt.states.questionFallback", { index: index + 1 }),
    options: JSON.stringify(options),
  };
};

const looksLikeQuestion = (question) =>
  Boolean(
    question &&
      (question.content ||
        question.questionContent ||
        question.stem ||
        question.type ||
        question.questionType ||
        question.questionTypeCode ||
        question.options ||
        question.choices ||
        question.optionList ||
        question.answerOptions),
  );

const normalizeQuizPayload = (payload) => {
  const source = payload?.data || payload || {};
  const quizData =
    source.quiz ||
    source.paper ||
    source.exam ||
    (source.title || source.id ? source : null);
  const rawQuestions = firstArray(
    source,
    source.questions,
    source.questionList,
    source.items,
    source.records,
    source.quiz?.questions,
    source.quiz?.questionList,
    source.paper?.questions,
    source.exam?.questions,
  );
  const normalizedQuestions = rawQuestions
    .filter(looksLikeQuestion)
    .map(normalizeQuestion);
  return {
    quiz:
      quizData ||
      (normalizedQuestions.length
        ? {
            id: quizId.value,
            title: t("quizAttempt.states.fallbackTitle", { id: quizId.value }),
          }
        : null),
    questions: normalizedQuestions,
  };
};

const resetAttemptState = () => {
  clearInterval(timer);
  timer = null;
  quiz.value = null;
  questions.value = [];
  attempt.value = null;
  submitted.value = false;
  submitUncertain.value = false;
  submitting.value = false;
  confirming.value = false;
  currentIndex.value = 0;
  answers.value = {};
  timeLeft.value = 0;
  loadError.value = "";
};

const loadQuizAttempt = async () => {
  const epoch = ++pageEpoch;
  const id = quizId.value;
  resetAttemptState();
  loading.value = true;
  if (!auth.isAuthenticated) {
    loading.value = false;
    return;
  }
  try {
    const { data } = await http.get(`/api/quizzes/${id}`, {
      silentHttpError: true,
    });
    if (!isCurrent(epoch, id)) return;
    const rawData = data?.data || data || {};
    const attemptRequired = Boolean(rawData?.attemptRequired);
    const normalized = normalizeQuizPayload(data);
    quiz.value = normalized.quiz;
    questions.value = normalized.questions;

    if (!questions.value.length && !attemptRequired) {
      return;
    }

    const { data: existingData } = await http.get(
      `/api/quizzes/${id}/attempt`,
      { silentHttpError: true },
    );
    if (!isCurrent(epoch, id)) return;
    const existing = existingData?.data;
    if (existing?.status) attempt.value = existing;
    else {
      const { data: startData } = await http.post(
        `/api/quizzes/${id}/start`,
        null,
        { silentHttpError: true },
      );
      if (!isCurrent(epoch, id)) return;
      attempt.value = startData?.data || startData;
    }

    // P1-01: 限时测验要求先开考计时后再拉取试题内容
    if (attemptRequired && !questions.value.length) {
      const { data: unlockedData } = await http.get(`/api/quizzes/${id}`, {
        silentHttpError: true,
      });
      if (!isCurrent(epoch, id)) return;
      const unlocked = normalizeQuizPayload(unlockedData);
      if (unlocked.quiz) quiz.value = unlocked.quiz;
      questions.value = unlocked.questions;
    }

    if (isFinished(attempt.value)) {
      submitted.value = true;
      return;
    }
    if (!questions.value.length) {
      return;
    }

    try {
      const restored =
        typeof attempt.value?.answers === "string"
          ? JSON.parse(attempt.value.answers)
          : attempt.value?.answers;
      if (restored && typeof restored === "object" && !Array.isArray(restored))
        answers.value = restored;
    } catch {
      // Keep an empty form when no valid saved answers exist.
    }
    const durationSeconds = Number(attempt.value?.remainingSeconds);
    if (
      !Number.isFinite(durationSeconds) ||
      durationSeconds < 0 ||
      attempt.value?.remainingSeconds == null
    ) {
      throw new Error("Missing server countdown");
    }
    timeLeft.value = Math.floor(durationSeconds);
    if (timeLeft.value === 0) {
      notify.warning(t("quizAttempt.messages.timeExpired"));
      return;
    }
    const deadline = window.performance.now() + timeLeft.value * 1000;
    timer = setInterval(() => {
      if (!isCurrent(epoch, id)) return;
      timeLeft.value = Math.max(
        0,
        Math.ceil((deadline - window.performance.now()) / 1000),
      );
      if (timeLeft.value <= 0) {
        clearInterval(timer);
        notify.warning(t("quizAttempt.messages.autoSubmit"));
        doSubmit();
      }
    }, 1000);
  } catch (e) {
    if (isCurrent(epoch, id)) loadError.value = getErrorMessage(e);
  } finally {
    if (isCurrent(epoch, id)) loading.value = false;
  }
};

const checkAttemptResult = async () => {
  if (submitting.value) return;
  const epoch = pageEpoch;
  const id = quizId.value;
  submitting.value = true;
  try {
    const { data } = await http.get(`/api/quizzes/${id}/attempt`, {
      silentHttpError: true,
    });
    if (!isCurrent(epoch, id)) return;
    const latest = data?.data || data;
    if (isFinished(latest)) {
      attempt.value = latest;
      submitted.value = true;
      submitUncertain.value = false;
    } else notify.warning(t("quizAttempt.messages.submitUnknown"));
  } catch {
    if (isCurrent(epoch, id))
      notify.warning(t("quizAttempt.messages.submitUnknown"));
  } finally {
    if (isCurrent(epoch, id)) submitting.value = false;
  }
};
const retryLoad = () => {
  loadQuizAttempt();
};

const goAssignments = () => {
  router.push("/assignments");
};

const leaveQuizPage = () => {
  if (typeof window !== "undefined" && window.history.length > 1) {
    router.back();
  } else if (quiz.value?.courseId) {
    router.push(`/course/${quiz.value.courseId}`);
  } else {
    router.push("/courses");
  }
};

onMounted(() => {
  document.addEventListener("visibilitychange", handleVisibilityChange);
  void loadQuizAttempt();
});

watch(
  () => route.params.id,
  () => void loadQuizAttempt(),
  { flush: "sync" },
);

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.isAuthenticated,
  ],
  () => {
    clearTimeout(warningTimer);
    tabSwitchWarning.value = false;
    tabSwitchCount.value = 0;
    void loadQuizAttempt();
  },
  { flush: "sync" },
);

watch(currentIndex, (next, previous) => {
  if (next !== previous) {
    void focusCurrentQuestion();
  }
});

onUnmounted(() => {
  disposed = true;
  pageEpoch += 1;
  clearInterval(timer);
  clearTimeout(warningTimer);
  document.removeEventListener("visibilitychange", handleVisibilityChange);
});

  return {
    quiz,
    questions,
    attempt,
    loading,
    submitted,
    submitUncertain,
    submitting,
    loadError,
    pendingReview,
    currentIndex,
    questionHeadingRef,
    answers,
    hasQuestions,
    currentQuestion,
    parsedOptions,
    timeLeft,
    tabSwitchWarning,
    tabSwitchCount,
    typeLabel,
    formatTime,
    isAnswered,
    toggleMulti,
    selectSingleOption,
    handleSingleOptionKeydown,
    selectQuestion,
    confirmSubmit,
    checkAttemptResult,
    retryLoad,
    goAssignments,
    leaveQuizPage,
    t,
  };
}
