import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { useAuthStore } from "@/store/auth";
import { useI18n } from "vue-i18n";
import { onBeforeRouteLeave, useRouter } from "vue-router";
import http from "@/api/http";
import { buildEvidenceNavigationTarget } from "@/utils/evidenceNavigation";
import { ElMessage } from "element-plus";
import { generatedQuizQuestions } from "@/utils/generatedQuizQuestions";
import { confirmAction } from "@/utils/notify";

export const TEACHQUESTIONGENERATOR_CONTEXT_KEY = Symbol("TeachQuestionGeneratorContext");

export function useTeachQuestionGenerator() {
const activeTab = ref("generate");

const sections = ref([]);

const sectionId = ref(null);

const questionCount = ref(5);

const questionTypes = ref(["choice", "truefalse", "blank", "short"]);

const difficulty = ref("medium");

const autoValidate = ref(true);

const includeFigures = ref(false);

const generating = ref(false);

const questions = ref([]);

const stats = ref(null);

const selectedFile = ref(null);

const mimicCount = ref(5);

const mimicking = ref(false);

const quizEvidence = ref([]);

const { t } = useI18n();

const router = useRouter();

const auth = useAuthStore();

let accountEpoch = 0,
  scopeEpoch = 0,
  generationEpoch = 0;

let generationController = null;

const sectionsLoading = ref(false),
  sectionsError = ref(false),
  generationError = ref("");

const uncertainDraft = ref(false),
  checkingDraft = ref(false),
  draftChecked = ref(false);

let pendingDraft = null;

const authorized = () =>
  Boolean(
    auth.token &&
      auth.profile?.id &&
      ["TEACHER", "ADMIN"].includes(auth.profile.role),
  );

const current = (epoch) => !disposed && epoch === accountEpoch && authorized();

const courses = ref([]);

const coursesError = ref(false);

const draftCourseId = ref(null);

const draftTitle = ref("");

const draftDuration = ref(30);

const draftError = ref("");

const savingDraft = ref(false);

const savedDraft = ref(null);

const sourceSection = ref(null);

const unverifiedGeneration = ref(true);

const busy = computed(
  () => generating.value || mimicking.value || savingDraft.value,
);

let disposed = false;

const protectUnload = (event) => {
  if (!questions.value.length && !busy.value && !uncertainDraft.value) return;
  if (savedDraft.value) return;
  event.preventDefault();
  event.returnValue = "";
};

const stopGeneration = () => {
  ++generationEpoch;
  generationController?.abort();
  generationController = null;
  generating.value = mimicking.value = false;
};

onUnmounted(() => {
  disposed = true;
  ++accountEpoch;
  stopGeneration();
  window.removeEventListener("beforeunload", protectUnload);
});

onBeforeRouteLeave(async () => {
  const account = accountEpoch;
  if (busy.value) return false;
  if ((questions.value.length && !savedDraft.value) || uncertainDraft.value) {
    const confirmed = await confirmAction(
      t(
        uncertainDraft.value
          ? "teach.questionGenerator.contract.discardUnknown"
          : "teach.questionGenerator.draft.discard",
      ),
    );
    return confirmed && current(account);
  }
  return true;
});

const resetDraft = (sourceSectionId = null) => {
  const section = sections.value.find(
    (item) => String(item.id) === String(sourceSectionId),
  );
  draftCourseId.value =
    courses.value.find(
      (course) => String(course.id) === String(section?.courseId),
    )?.id || null;
  draftTitle.value = section?.title || "";
  sourceSection.value = section
    ? { id: section.id, courseId: section.courseId }
    : null;
  draftError.value = coursesError.value
    ? t("teach.questionGenerator.draft.coursesFailed")
    : "";
  savedDraft.value = null;
};

const loadCourses = async () => {
  if (!authorized()) return;
  const account = accountEpoch;
  coursesError.value = false;
  try {
    const { data } = await http.get("/api/courses/teaching", {
      silentHttpError: true,
    });
    if (!current(account)) return;
    if (!Array.isArray(data?.data)) throw new Error("Invalid courses");
    courses.value = data.data;
    if (draftError.value === t("teach.questionGenerator.draft.coursesFailed"))
      draftError.value = "";
  } catch {
    if (current(account)) {
      courses.value = [];
      coursesError.value = true;
      draftError.value = t("teach.questionGenerator.draft.coursesFailed");
    }
  }
};

const openSavedDraft = () => {
  if (authorized() && savedDraft.value)
    router.push(`/teach/quiz/${savedDraft.value.id}`);
};

const parseJson = (value) => {
  if (typeof value !== "string") return value;
  try {
    return JSON.parse(value);
  } catch {
    return value;
  }
};

const matchesDraft = (value, pending) => {
  const quiz = value?.quiz;
  return (
    quiz?.id === pending.id &&
    quiz.status === "DRAFT" &&
    String(quiz.courseId) === String(pending.body.quiz.courseId) &&
    String(quiz.sectionId ?? "") ===
      String(pending.body.quiz.sectionId ?? "") &&
    quiz.title === pending.body.quiz.title &&
    quiz.durationMinutes === pending.body.quiz.durationMinutes &&
    Array.isArray(value.questions) &&
    value.questions.length === pending.body.questions.length &&
    value.questions.every((question, i) => {
      const expected = pending.body.questions[i];
      return (
        question.type === expected.type &&
        question.content === expected.content &&
        question.score === expected.score &&
        JSON.stringify(parseJson(question.options) ?? null) ===
          JSON.stringify(expected.options) &&
        JSON.stringify(parseJson(question.answer)) ===
          JSON.stringify(parseJson(expected.answer))
      );
    })
  );
};

const checkDraft = async () => {
  if (!authorized() || checkingDraft.value || !pendingDraft) return false;
  const account = accountEpoch,
    pending = pendingDraft;
  checkingDraft.value = true;
  draftChecked.value = false;
  try {
    if (pending.id) {
      const { data } = await http.get(`/api/quizzes/${pending.id}`, {
        silentHttpError: true,
      });
      if (!current(account) || pending !== pendingDraft) return false;
      if (!matchesDraft(data?.data, pending))
        throw new Error("Unconfirmed draft");
      savedDraft.value = data.data.quiz;
      uncertainDraft.value = false;
      draftError.value = "";
      return true;
    }
    await http.get(`/api/quizzes/course/${pending.body.quiz.courseId}`, {
      silentHttpError: true,
    });
    if (!current(account) || pending !== pendingDraft) return false;
    // A matching title is not a request identity. Do not claim this write succeeded.
    draftChecked.value = true;
    return false;
  } catch {
    if (current(account))
      draftError.value = t("teach.questionGenerator.contract.unknownSave");
    return false;
  } finally {
    if (current(account)) checkingDraft.value = false;
  }
};

const discardUncertainDraft = async () => {
  if (!uncertainDraft.value || !draftChecked.value || checkingDraft.value)
    return;
  const account = accountEpoch;
  if (
    !(await confirmAction(
      t("teach.questionGenerator.contract.discardUnknown"),
    )) ||
    !current(account)
  )
    return;
  questions.value = [];
  quizEvidence.value = [];
  stats.value = null;
  pendingDraft = null;
  uncertainDraft.value = draftChecked.value = false;
  resetDraft();
};

const saveDraft = async () => {
  if (
    !authorized() ||
    busy.value ||
    checkingDraft.value ||
    uncertainDraft.value ||
    savedDraft.value ||
    unverifiedGeneration.value
  )
    return;
  draftError.value = "";
  if (
    !courses.value.some(
      (course) => String(course.id) === String(draftCourseId.value),
    ) ||
    !draftTitle.value.trim() ||
    !Number.isInteger(draftDuration.value) ||
    draftDuration.value < 1 ||
    draftDuration.value > 1440
  ) {
    draftError.value = t("teach.questionGenerator.draft.required");
    return;
  }
  let payload;
  try {
    payload = generatedQuizQuestions(questions.value, (number) =>
      t("teach.questionGenerator.draft.invalidQuestion", { number }),
    );
  } catch (error) {
    draftError.value = error.message;
    return;
  }
  if (!payload.length) return;
  const account = accountEpoch;
  const body = {
    quiz: {
      courseId: draftCourseId.value,
      title: draftTitle.value.trim(),
      durationMinutes: draftDuration.value,
      ...(sourceSection.value &&
      String(sourceSection.value.courseId) === String(draftCourseId.value)
        ? { sectionId: sourceSection.value.id }
        : {}),
    },
    questions: payload,
  };
  pendingDraft = { body, id: null };
  savingDraft.value = true;
  try {
    const { data } = await http.post("/api/quizzes/drafts", body, {
      silentHttpError: true,
    });
    if (!current(account)) return;
    if (
      !Number.isSafeInteger(data?.data?.id) ||
      data.data.id <= 0 ||
      data.data.status !== "DRAFT"
    )
      throw new Error("Unconfirmed draft creation");
    pendingDraft.id = data.data.id;
    if (!(await checkDraft())) throw new Error("Unconfirmed draft readback");
    if (current(account))
      ElMessage.success(
        t("teach.questionGenerator.draft.saved", {
          title: savedDraft.value.title,
        }),
      );
  } catch (error) {
    if (!current(account)) return;
    const status = Number(error?.response?.status),
      code = Number(error?.response?.data?.code);
    uncertainDraft.value =
      status >= 500 ||
      code >= 500 ||
      !((status >= 400 && status < 500) || (code >= 400 && code < 500));
    draftError.value = uncertainDraft.value
      ? t("teach.questionGenerator.contract.unknownSave")
      : error?.response?.data?.msg ||
        t("teach.questionGenerator.draft.saveFailed");
    if (uncertainDraft.value) await checkDraft();
  } finally {
    if (current(account)) savingDraft.value = false;
  }
};

const selectedSectionTitle = computed(
  () =>
    sections.value.find((section) => section.id === sectionId.value)?.title ||
    t("teach.questionGenerator.fields.sectionPlaceholder"),
);

const selectedTypesLabel = computed(
  () =>
    questionTypes.value.map((type) => getTypeLabel(type)).join(" / ") ||
    t("teach.questionGenerator.fields.types"),
);

const autoValidateLabel = computed(() =>
  autoValidate.value
    ? t("teach.questionGenerator.workspace.qualityOn")
    : t("teach.questionGenerator.workspace.qualityOff"),
);

const qualityChecks = computed(() => [
  t("teach.questionGenerator.workspace.checkEvidence"),
  t("teach.questionGenerator.workspace.checkAnswer"),
  t("teach.questionGenerator.workspace.checkReview"),
]);

const getTypeTagType = (type) =>
  ({
    choice: "primary",
    truefalse: "success",
    short: "warning",
  })[type] || "info";

const getTypeLabel = (type) =>
  ({
    choice: t("teach.questionGenerator.types.choice"),
    truefalse: t("teach.questionGenerator.types.truefalse"),
    short: t("teach.questionGenerator.types.short"),
    blank: t("teach.questionGenerator.types.blank"),
  })[type] || type;

const getDifficultyLabel = (d) =>
  ({
    easy: t("teach.questionGenerator.difficulty.easy"),
    medium: t("teach.questionGenerator.difficulty.medium"),
    hard: t("teach.questionGenerator.difficulty.hard"),
  })[d] || d;

const formatAnswer = (q) => {
  if (q.answer === undefined) return "-";
  if (typeof q.answer === "number" && q.options) {
    return String.fromCharCode(65 + q.answer);
  }
  if (typeof q.answer === "boolean") {
    return q.answer
      ? t("teach.questionGenerator.answer.true")
      : t("teach.questionGenerator.answer.false");
  }
  return q.answer;
};

const questionEvidence = (question) =>
  Array.isArray(question?.evidence)
    ? question.evidence
    : Array.isArray(question?.sources)
      ? question.sources
      : [];

const normalizeQuestion = (question) => ({
  ...question,
  text:
    question?.text ||
    question?.question ||
    question?.stem ||
    question?.title ||
    question?.content ||
    "",
  validated: question?.validated ?? question?.validationStatus,
  validationNote: question?.validationNote || question?.validationMessage || "",
});

const normalizeQuestions = (items = []) =>
  Array.isArray(items) ? items.map(normalizeQuestion) : [];

const formatPassRate = (value) => {
  return typeof value === "number" &&
    Number.isFinite(value) &&
    value >= 0 &&
    value <= 1
    ? (value * 100).toFixed(1)
    : "—";
};

const getReviewStateLabel = (question) => {
  if (question?.validated === true)
    return t("teach.questionGenerator.results.reviewPassed");
  if (question?.validated === false)
    return t("teach.questionGenerator.results.reviewNeedsAttention");
  return t("teach.questionGenerator.results.reviewPending");
};

const getReviewStateClass = (question) => ({
  "is-passed": question?.validated === true,
  "is-warning": question?.validated === false,
  "is-pending": question?.validated !== true && question?.validated !== false,
});

const generate = async () => {
  if (!authorized() || busy.value || uncertainDraft.value) return;
  if (!sectionId.value) {
    ElMessage.warning(t("teach.questionGenerator.messages.selectSection"));
    return;
  }
  generating.value = true;
  generationError.value = "";
  const account = accountEpoch,
    version = ++generationEpoch;
  generationController = new globalThis.AbortController();
  const controller = generationController;
  const sourceSectionId = sectionId.value;
  const request = {
    sectionId: sourceSectionId,
    types: [...questionTypes.value],
    count: questionCount.value,
    difficulty: difficulty.value,
    autoValidate: autoValidate.value,
    ...(includeFigures.value ? { includeFigures: true } : {}),
  };
  try {
    if (
      questions.value.length &&
      !savedDraft.value &&
      !(await confirmAction(t("teach.questionGenerator.draft.replace")))
    )
      return;
    if (!current(account) || version !== generationEpoch) return;
    const { data } = await http.post("/api/ai/quiz/generate", request, {
      signal: controller.signal,
      silentHttpError: true,
    });
    const res = data.data || {};
    if (!current(account) || version !== generationEpoch) return;
    if (!Array.isArray(res.questions))
      throw new Error("Invalid generation response");
    questions.value = normalizeQuestions(res.questions);
    unverifiedGeneration.value = res.mock !== false;
    resetDraft(sourceSectionId);
    quizEvidence.value = Array.isArray(res.evidence) ? res.evidence : [];
    stats.value = {
      requested: res.requested ?? request.count,
      generated: res.generated ?? questions.value.length,
      validated: res.validated,
      passRate: formatPassRate(res.passRate),
      durationMs:
        typeof res.durationMs === "number" && res.durationMs >= 0
          ? res.durationMs
          : "—",
    };
    ElMessage.success(
      t("teach.questionGenerator.messages.generateSuccess", {
        count: questions.value.length,
      }),
    );
  } catch {
    if (current(account) && version === generationEpoch)
      generationError.value = t(
        "teach.questionGenerator.messages.generateFailed",
      );
  } finally {
    if (current(account) && version === generationEpoch)
      generating.value = false;
  }
};

const handleFileChange = (file) => {
  selectedFile.value = file.raw;
};

const mimicExam = async () => {
  if (!authorized() || busy.value || uncertainDraft.value) return;
  if (!selectedFile.value) {
    ElMessage.warning(t("teach.questionGenerator.messages.uploadPdf"));
    return;
  }
  mimicking.value = true;
  generationError.value = "";
  const account = accountEpoch,
    version = ++generationEpoch,
    file = selectedFile.value,
    count = mimicCount.value;
  generationController = new globalThis.AbortController();
  const controller = generationController;
  try {
    if (
      questions.value.length &&
      !savedDraft.value &&
      !(await confirmAction(t("teach.questionGenerator.draft.replace")))
    )
      return;
    if (!current(account) || version !== generationEpoch) return;
    const formData = new FormData();
    formData.append("file", file);
    formData.append("count", count);

    const { data } = await http.post("/api/ai/quiz/mimic", formData, {
      signal: controller.signal,
      silentHttpError: true,
    });
    const res = data.data || {};
    if (!current(account) || version !== generationEpoch) return;
    if (!Array.isArray(res.questions))
      throw new Error("Invalid generation response");
    questions.value = normalizeQuestions(res.questions);
    unverifiedGeneration.value = res.mock !== false;
    resetDraft();
    quizEvidence.value = Array.isArray(res.evidence) ? res.evidence : [];
    stats.value = {
      requested: res.requested ?? count,
      generated: res.generated ?? questions.value.length,
      validated: res.validated,
      passRate: formatPassRate(res.passRate),
      durationMs:
        typeof res.durationMs === "number" && res.durationMs >= 0
          ? res.durationMs
          : "—",
    };
    ElMessage.success(
      t("teach.questionGenerator.messages.mimicSuccess", {
        count: questions.value.length,
      }),
    );
  } catch {
    if (current(account) && version === generationEpoch)
      generationError.value = t("teach.questionGenerator.messages.mimicFailed");
  } finally {
    if (current(account) && version === generationEpoch)
      mimicking.value = false;
  }
};

const openEvidence = (item) => {
  const target = buildEvidenceNavigationTarget(item, item?.courseId);
  if (target) {
    router.push(target);
    return;
  }
  ElMessage.warning(t("teach.questionGenerator.results.evidenceInvalid"));
};

const validateSingle = async (q) => {
  if (!authorized() || busy.value || uncertainDraft.value || q.validating)
    return;
  const account = accountEpoch;
  q.validating = true;
  try {
    const { data } = await http.post("/api/ai/quiz/validate", {
      type: q.type,
      stem: q.text || q.question || q.stem,
      options: q.options,
      answer: Array.isArray(q.answer)
        ? q.answer.join("、")
        : String(q.answer ?? ""),
    });
    if (!current(account) || !questions.value.includes(q)) return;
    if (typeof data.data?.valid !== "boolean")
      throw new Error("Invalid validation result");
    q.validated = data.data.valid;
    q.validationNote = data.data?.message || data.data?.note || "";
  } catch (e) {
    if (!current(account) || !questions.value.includes(q)) return;
    ElMessage.error(
      e?.response?.data?.msg ||
        t("teach.questionGenerator.messages.validateFailed"),
    );
  } finally {
    q.validating = false;
  }
};

const loadSections = async () => {
  if (!authorized()) return;
  const account = accountEpoch,
    version = ++scopeEpoch;
  sectionsLoading.value = true;
  sectionsError.value = false;
  try {
    const { data } = await http.get("/api/sections", {
      params: { page: 1, size: 100 },
      silentHttpError: true,
    });
    if (!current(account) || version !== scopeEpoch) return;
    const rows = data?.data?.records ?? data?.data;
    if (!Array.isArray(rows)) throw new Error("Invalid sections");
    sections.value = rows;
  } catch {
    if (current(account) && version === scopeEpoch) {
      sections.value = [];
      sectionsError.value = true;
    }
  } finally {
    if (current(account) && version === scopeEpoch)
      sectionsLoading.value = false;
  }
};

const resetAccount = () => {
  ++accountEpoch;
  ++scopeEpoch;
  stopGeneration();
  sections.value = [];
  courses.value = [];
  questions.value = [];
  quizEvidence.value = [];
  sectionId.value = selectedFile.value = stats.value = null;
  savingDraft.value =
    checkingDraft.value =
    uncertainDraft.value =
    draftChecked.value =
      false;
  pendingDraft = null;
  coursesError.value = sectionsError.value = false;
  generationError.value = "";
  unverifiedGeneration.value = true;
  resetDraft();
  if (authorized()) {
    void loadSections();
    void loadCourses();
  }
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.profile?.role,
    () => Boolean(auth.token),
  ],
  resetAccount,
  { flush: "sync" },
);

onMounted(() => {
  window.addEventListener("beforeunload", protectUnload);
  resetAccount();
});

  return {
    activeTab,
    sections,
    sectionId,
    questionCount,
    questionTypes,
    difficulty,
    autoValidate,
    includeFigures,
    generating,
    questions,
    stats,
    selectedFile,
    mimicCount,
    mimicking,
    quizEvidence,
    t,
    router,
    auth,
    accountEpoch,
    scopeEpoch,
    generationEpoch,
    generationController,
    sectionsLoading,
    sectionsError,
    generationError,
    uncertainDraft,
    checkingDraft,
    draftChecked,
    pendingDraft,
    authorized,
    current,
    courses,
    coursesError,
    draftCourseId,
    draftTitle,
    draftDuration,
    draftError,
    savingDraft,
    savedDraft,
    sourceSection,
    unverifiedGeneration,
    busy,
    disposed,
    protectUnload,
    stopGeneration,
    resetDraft,
    loadCourses,
    openSavedDraft,
    parseJson,
    matchesDraft,
    checkDraft,
    discardUncertainDraft,
    saveDraft,
    selectedSectionTitle,
    selectedTypesLabel,
    autoValidateLabel,
    qualityChecks,
    getTypeTagType,
    getTypeLabel,
    getDifficultyLabel,
    formatAnswer,
    questionEvidence,
    normalizeQuestion,
    normalizeQuestions,
    formatPassRate,
    getReviewStateLabel,
    getReviewStateClass,
    generate,
    handleFileChange,
    mimicExam,
    openEvidence,
    validateSingle,
    loadSections,
    resetAccount,
  };
}
