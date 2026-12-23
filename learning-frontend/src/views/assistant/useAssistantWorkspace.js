import {
  computed,
  nextTick,
  onMounted,
  onUnmounted,
  ref,
  shallowRef,
  watch,
} from "vue";
import { useI18n } from "vue-i18n";
import { useRoute, useRouter } from "vue-router";
import { ElMessage, ElMessageBox } from "element-plus";
import dayjs from "dayjs";
import { useAuthStore } from "../../store/auth";
import http from "../../api/http";
import {
  createAssistantSession,
  clearAssistantMemories,
  confirmAssistantMemory,
  deleteAssistantMemory,
  deleteAssistantSession,
  generateAssistantQuizDraft,
  getAssistantSession,
  listAssistantMemories,
  listAssistantSavedAssets,
  listAssistantSessions,
  listAssistantTurns,
  listTrashedAssistantSavedAssets,
  listTrashedAssistantSessions,
  permanentlyDeleteAssistantSavedAsset,
  permanentlyDeleteAssistantSession,
  restoreAssistantSavedAsset,
  restoreAssistantSession,
  saveAssistantAsset,
  sendAssistantChat,
  softDeleteAssistantSavedAsset,
  stopAssistantTurn,
  updateAssistantMemory,
  updateAssistantMemoryStatus,
  updateAssistantSession,
  updateAssistantSessionPinnedRefs,
} from "../../api/assistantApi";
import {
  continueAssistantTurn,
  listAssistantMemoryL1Traces,
  requestAnswerNow,
  resumeAssistantTurn,
  streamAssistantChat,
  synthesizeCourseMemory,
} from "../../api/assistantStreamApi";
import { buildAssistantInsights } from "../assistantInsights";
import { buildEvidenceNavigationTarget } from "@/utils/evidenceNavigation";
import {
  createAssistantTurnToken,
  shouldAppendAssistantTurn,
  shouldCleanActiveTurn,
  stopAssistantTurnToken,
} from "../assistantTurnState";
import {
  buildSavedAssetIntent,
  normalizeSavedAssetList,
  resolveLatestPersistedAssetSource,
} from "../assistantSavedAssets";
import { sanitizeMarkdown } from "../../utils/sanitize";
import { useAssistantMotion } from "../../hooks/useAssistantMotion";

export const ASSISTANT_CONTEXT_KEY = Symbol("AssistantContext");

export function useAssistantWorkspace() {
const auth = useAuthStore();

const router = useRouter();

const route = useRoute();

const { t, tm } = useI18n();

const assistantMotion = useAssistantMotion();

const userInitial = computed(() =>
  (auth.profile?.nickname || auth.profile?.username || "U").charAt(0),
);

const messages = ref([]),
  inputText = ref(""),
  isTyping = ref(false),
  inputRef = ref(null),
  messagesContainer = ref(null),
  sessions = ref([]),
  sessionsUnavailable = ref(false),
  activeSessionId = ref(null),
  courses = ref([]),
  selectedCourseId = ref(null),
  showCourseDropdown = ref(false),
  memories = ref([]),
  memoryLoading = ref(false),
  memoryError = ref(""),
  memorySuccess = ref(""),
  memoryScope = ref("COURSE"),
  memoryStatus = ref("ALL"),
  memoryClearBusy = ref(false),
  memoryItemBusy = ref({}),
  memoryItemErrors = ref({}),
  savedAssets = ref([]),
  savedAssetLoading = ref(false),
  savedAssetError = ref(""),
  savedAssetSuccess = ref(""),
  saveAssetBusy = ref(false),
  draftMode = ref(false),
  draftCount = ref(3),
  pinnedRefs = ref([]),
  turnRefs = ref([]),
  sessionViewMode = ref("active"),
  trashedSessions = ref([]),
  trashedSessionsLoading = ref(false),
  savedAssetViewMode = ref("active"),
  trashedSavedAssets = ref([]),
  trashedSavedAssetsLoading = ref(false),
  l1Traces = ref([]),
  l1TracesLoading = ref(false),
  synthesizeBusy = ref(false),
  continuingTurnId = ref(null);

const courseDropdownTriggerRef = ref(null);

const courseDropdownMenuRef = ref(null);

const composerShellRef = ref(null);

const activeTurnId = ref(null);

const activeTurnSessionId = ref(null);

const activeTurnToken = shallowRef(null);

const turnEpoch = ref(0);

let accountLoadEpoch = 0;

let activeStreamController = null;

const abortActiveStream = () => {
  if (activeStreamController) {
    try {
      activeStreamController.abort();
    } catch {
      // ignore abort error
    }
    activeStreamController = null;
  }
};

const latestSaveAnchor = ref(null);

const savedAssetIntentKeys = ref({});

const loadSessionRequestId = ref(0);

let disposed = false;

let memoryViewEpoch = 0;

let savedAssetViewEpoch = 0;

let memoryLoadRequestId = 0;

let savedAssetLoadRequestId = 0;

let memorySuccessTimer;

let savedAssetSuccessTimer;

let composerViewportHeight = null;

let composerViewportReduced = false;

let composerViewportFrame = null;

let composerViewportEpoch = 0;

const composerViewport = window.visualViewport;

const visibleViewportHeight = () =>
  Math.min(window.innerHeight, composerViewport?.height ?? window.innerHeight);

const cancelComposerViewportFrame = () => {
  composerViewportEpoch += 1;
  if (composerViewportFrame !== null)
    window.cancelAnimationFrame(composerViewportFrame);
  composerViewportFrame = null;
};

const resetComposerViewport = (event) => {
  if (
    event?.relatedTarget &&
    composerShellRef.value?.contains(event.relatedTarget)
  )
    return;
  cancelComposerViewportFrame();
  composerViewportHeight = null;
  composerViewportReduced = false;
};

const trackComposerViewport = () => {
  cancelComposerViewportFrame();
  composerViewportHeight = visibleViewportHeight();
};

const queueComposerVisibility = () => {
  cancelComposerViewportFrame();
  if (
    disposed ||
    window.innerWidth > 768 ||
    !composerShellRef.value?.contains(document.activeElement)
  )
    return;
  const epoch = composerViewportEpoch;
  composerViewportFrame = window.requestAnimationFrame(() => {
    if (epoch !== composerViewportEpoch) return;
    composerViewportFrame = null;
    const shell = composerShellRef.value;
    if (
      disposed ||
      window.innerWidth > 768 ||
      !shell?.isConnected ||
      !shell.contains(document.activeElement)
    )
      return;
    const rect = shell.getBoundingClientRect();
    const top = (composerViewport?.offsetTop || 0) + 12;
    const bottom =
      Math.min(
        window.innerHeight,
        (composerViewport?.offsetTop || 0) + visibleViewportHeight(),
      ) - 12;
    const delta =
      rect.bottom > bottom
        ? rect.bottom - bottom
        : rect.top < top
          ? rect.top - top
          : 0;
    if (delta) window.scrollBy({ top: delta, behavior: "instant" });
  });
};

const keepFocusedComposerVisible = () => {
  const nextHeight = visibleViewportHeight();
  if (nextHeight === composerViewportHeight) return;
  const previousHeight = composerViewportHeight;
  composerViewportHeight = nextHeight;
  cancelComposerViewportFrame();
  if (previousHeight === null || nextHeight >= previousHeight) {
    composerViewportReduced = false;
    return;
  }
  composerViewportReduced = true;
  queueComposerVisibility();
};

const captureMemoryView = () => {
  const epoch = memoryViewEpoch;
  return () => !disposed && epoch === memoryViewEpoch;
};

const captureSavedAssetView = () => {
  const epoch = savedAssetViewEpoch;
  return () => !disposed && epoch === savedAssetViewEpoch;
};

const MAX_SESSIONS = 30,
  MAX_MESSAGES_PER_SESSION = 200;

const memoryStatusPriority = {
  SUGGESTION: 0,
  ACTIVE: 1,
  DEACTIVATED: 2,
  DELETED: 3,
};

const assistantMemories = computed(() =>
  [...memories.value].sort((a, b) => {
    const statusDelta =
      (memoryStatusPriority[a?.status] ?? 9) -
      (memoryStatusPriority[b?.status] ?? 9);
    if (statusDelta !== 0) return statusDelta;
    return (
      new Date(b?.updatedAt || b?.createdAt || 0) -
      new Date(a?.updatedAt || a?.createdAt || 0)
    );
  }),
);

const assistantSavedAssets = computed(() =>
  [...savedAssets.value].sort(
    (a, b) =>
      new Date(b?.createdAt || b?.updatedAt || 0) -
      new Date(a?.createdAt || a?.updatedAt || 0),
  ),
);

const toIso = (value) => {
  if (!value) return null;
  if (typeof value === "string") return value;
  if (value instanceof Date) return value.toISOString();
  try {
    return new Date(value).toISOString();
  } catch {
    return null;
  }
};

const normalizeMessagesForStorage = (list) =>
  !Array.isArray(list)
    ? []
    : list.slice(-MAX_MESSAGES_PER_SESSION).map((item) => ({
        role: item?.role === "assistant" ? "assistant" : "user",
        turnId: item?.turnId ?? null,
        content: String(item?.content ?? ""),
        timestamp: toIso(item?.timestamp) || new Date().toISOString(),
        ...(item?.draft ? { draft: normalizeQuizDraft(item.draft) } : {}),
        ...(item?.turnRequestId
          ? { turnRequestId: String(item.turnRequestId) }
          : {}),
        ...(item?.finishReason ? { finishReason: String(item.finishReason) } : {}),
        ...(item?.truncated ? { truncated: true } : {}),
        evidence: Array.isArray(item?.evidence)
          ? item.evidence
          : Array.isArray(item?.sources)
            ? item.sources
            : [],
      }));

const buildSessionTitle = (text) => {
  const raw = String(text || "").trim();
  if (!raw) return t("assistant.workspace.sessions.newSession");
  return raw.length > 18 ? `${raw.slice(0, 18)}...` : raw;
};

const normalizeSessionQuery = (value) =>
  Array.isArray(value) ? String(value[0] ?? "") : String(value ?? "");

const createAssistantTurnId = () => {
  if (globalThis.crypto?.randomUUID) return globalThis.crypto.randomUUID();
  return `turn-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
};

const isCurrentSession = (sessionId) =>
  Boolean(sessionId) && String(activeSessionId.value) === String(sessionId);

const syncSessionRoute = async (sessionId) => {
  const nextSessionId =
    sessionId == null || sessionId === "" ? "" : String(sessionId);
  const currentSessionId = normalizeSessionQuery(route.query?.session);
  if (currentSessionId === nextSessionId) return;
  const nextQuery = { ...(route.query || {}) };
  if (nextSessionId) nextQuery.session = nextSessionId;
  else delete nextQuery.session;
  await router.replace({
    path: route.path,
    query: nextQuery,
    hash: route.hash,
  });
};

const nextTurnEpoch = () => {
  turnEpoch.value += 1;
  return turnEpoch.value;
};

const isCurrentTurnToken = (requestToken, requestSessionId) =>
  shouldAppendAssistantTurn({
    activeSessionId: activeSessionId.value,
    activeToken: activeTurnToken.value,
    currentEpoch: turnEpoch.value,
    requestSessionId,
    requestToken,
  });

const invalidateActiveTurn = () => {
  preparationEpoch++;
  preparingMessage.value = false;
  abortActiveStream();
  if (activeTurnToken.value) stopAssistantTurnToken(activeTurnToken.value);
  nextTurnEpoch();
  activeTurnToken.value = null;
  activeTurnId.value = null;
  activeTurnSessionId.value = null;
  isTyping.value = false;
};

const syncVisibleTurnState = () => {
  if (
    activeTurnSessionId.value &&
    String(activeTurnSessionId.value) !== String(activeSessionId.value)
  ) {
    isTyping.value = false;
  }
};

const invalidateActiveTurnForSession = (sessionId) => {
  const requestTurnId = activeTurnId.value;
  if (
    !sessionId ||
    !requestTurnId ||
    !activeTurnToken.value ||
    !activeTurnSessionId.value ||
    String(activeTurnSessionId.value) !== String(sessionId)
  ) {
    return;
  }
  invalidateActiveTurn();
};

const normalizeSession = (
  item,
  fallbackTimestamp = new Date().toISOString(),
) => {
  const createdAt = toIso(item?.createdAt) || fallbackTimestamp;
  return {
    id: item?.id == null ? null : String(item.id),
    courseId: item?.courseId ?? null,
    title: item?.title || t("assistant.workspace.sessions.newSession"),
    createdAt,
    updatedAt: toIso(item?.updatedAt) || createdAt,
    messages: normalizeMessagesForStorage(item?.messages),
    messageCount: Number(item?.messageCount || item?.messages?.length || 0),
    pinnedRefs: Array.isArray(item?.pinnedRefs) ? item.pinnedRefs : [],
    deletedAt: item?.deletedAt || null,
  };
};

const normalizeMemory = (item) => ({
  id: item?.id == null ? null : String(item.id),
  courseId: item?.courseId ?? null,
  content: String(item?.content || ""),
  status: String(item?.status || "SUGGESTION").toUpperCase(),
  scopeType: String(item?.scopeType || "COURSE").toUpperCase(),
  sourceSessionId: item?.sourceSessionId ?? null,
  sourceMessageId: item?.sourceMessageId ?? null,
  sourceTurnId: item?.sourceTurnId || null,
  useCount: Number(item?.useCount ?? 0),
  lastUsedAt: toIso(item?.lastUsedAt),
  createdAt: toIso(item?.createdAt) || new Date().toISOString(),
  updatedAt: toIso(item?.updatedAt),
  memoryLayer: String(item?.memoryLayer || "L2").toUpperCase(),
  sourceType: item?.sourceType || null,
  sourceRefId: item?.sourceRefId ?? null,
  evidenceIds: Array.isArray(item?.evidenceIds) ? item.evidenceIds : [],
  confidence: item?.confidence ?? null,
});

const sortSessions = (list) =>
  [...list].sort(
    (a, b) =>
      new Date(b?.updatedAt || b?.createdAt || 0) -
      new Date(a?.updatedAt || a?.createdAt || 0),
  );

const currentCourseName = computed(() => {
  if (!courses.value.length) return t("assistant.workspace.courses.empty");
  const course = courses.value.find(
    (item) => item.id === selectedCourseId.value,
  );
  return course?.title || t("assistant.workspace.courses.select");
});

const courseDetailTo = computed(() =>
  selectedCourseId.value ? `/course/${selectedCourseId.value}` : "/courses",
);

const assistantCourseHint = computed(() =>
  sessions.value.length
    ? `${t("assistant.workspace.sessions.title")} · ${sessions.value.length} · ${t("assistant.workspace.quickActions.title")}`
    : t("assistant.workspace.sessions.empty"),
);

const lastUserMessage = computed(() =>
  [...messages.value].reverse().find((item) => item?.role === "user"),
);

const lastAssistantMessage = computed(() =>
  [...messages.value].reverse().find((item) => item?.role === "assistant"),
);

const latestEvidence = computed(() =>
  assistantEvidence(lastAssistantMessage.value),
);

const workflowSummary = computed(() => {
  if (!messages.value.length)
    return t("assistant.workspace.workflow.emptySummary");
  const question = lastUserMessage.value?.content?.trim();
  if (!question) return t("assistant.workspace.workflow.emptySummary");
  return t("assistant.workspace.workflow.summary", {
    question: question.length > 32 ? `${question.slice(0, 32)}...` : question,
  });
});

const workflowStages = computed(() => [
  {
    key: "decompose",
    label: t("assistant.workspace.workflow.steps.decompose.label"),
    summary:
      lastUserMessage.value?.content?.trim() ||
      t("assistant.workspace.workflow.steps.decompose.empty"),
    active: !!lastUserMessage.value,
  },
  {
    key: "plan",
    label: t("assistant.workspace.workflow.steps.plan.label"),
    summary: t("assistant.workspace.workflow.steps.plan.summary"),
    active: !!lastUserMessage.value && !isTyping.value,
  },
  {
    key: "evidence",
    label: t("assistant.workspace.workflow.steps.evidence.label"),
    summary: latestEvidence.value.length
      ? t("assistant.workspace.workflow.steps.evidence.summary", {
          count: latestEvidence.value.length,
        })
      : t("assistant.workspace.workflow.steps.evidence.empty"),
    active: latestEvidence.value.length > 0,
  },
  {
    key: "answer",
    label: t("assistant.workspace.workflow.steps.answer.label"),
    summary: lastAssistantMessage.value?.content?.trim()
      ? normalizeDisplayMessage(lastAssistantMessage.value.content).slice(
          0,
          120,
        )
      : t("assistant.workspace.workflow.steps.answer.empty"),
    active: !!lastAssistantMessage.value,
  },
  {
    key: "next",
    label: t("assistant.workspace.workflow.steps.next.label"),
    summary: t("assistant.workspace.workflow.steps.next.summary"),
    active: !!messages.value.length,
  },
]);

const assistantEvidenceCount = computed(() => latestEvidence.value.length);

const assistantInsights = computed(() =>
  buildAssistantInsights({
    t,
    messages: messages.value,
    lastUserMessage: lastUserMessage.value,
    assistantEvidenceCount: assistantEvidenceCount.value,
    isTyping: isTyping.value,
  }),
);

const assistantCurrentFocus = computed(
  () => assistantInsights.value.currentFocus,
);

const assistantCurrentFocusHint = computed(
  () => assistantInsights.value.currentFocusHint,
);

const assistantEvidenceHint = computed(
  () => assistantInsights.value.evidenceHint,
);

const assistantNextAction = computed(() => assistantInsights.value.nextAction);

const assistantNextActionHint = computed(
  () => assistantInsights.value.nextActionHint,
);

const assistantInsightSummary = computed(() => assistantInsights.value.summary);

const quickPrompts = computed(() => tm("assistant.workspace.quickPrompts"));

const formatTime = (timestamp) =>
  timestamp ? dayjs(timestamp).format("HH:mm") : "";

const formatDate = (date) => (date ? dayjs(date).format("MM/DD") : "");

const normalizeDisplayMessage = (content) =>
  String(content ?? "")
    .replace(/一无所知/g, "刚开始接触")
    .replace(/无所知/g, "初步了解")
    .replace(/报错/g, "调试现象")
    .replace(/错误/g, "问题");

const normalizeQuizDraft = (draft) => {
  if (String(draft?.kind || "").toUpperCase() !== "QUIZ_DRAFT") return null;
  const questions = Array.isArray(draft?.questions) ? draft.questions : [];
  const evidence = Array.isArray(draft?.evidence) ? draft.evidence : [];
  const evidenceIds = new Set(
    evidence.map((item) => String(item?.evidenceId || "")).filter(Boolean),
  );
  if (
    !questions.length ||
    questions.length > 5 ||
    !evidenceIds.size ||
    !draft.courseId
  )
    return null;
  if (
    questions.some(
      (question) =>
        !["choice", "text"].includes(question?.type) ||
        [question?.stem, question?.answer, question?.explanation].some(
          (value) => typeof value !== "string" || !value.trim(),
        ) ||
        !Array.isArray(question?.options) ||
        question.options.some((value) => typeof value !== "string") ||
        !Array.isArray(question?.citationIds) ||
        !question.citationIds.length ||
        question.citationIds.some(
          (id) => typeof id !== "string" || !evidenceIds.has(id),
        ),
    )
  )
    return null;
  return {
    kind: "QUIZ_DRAFT",
    courseId: draft?.courseId ?? null,
    evidence,
    questions: questions.map((question) => ({
      stem: String(question?.stem || question?.question || "").trim(),
      options: Array.isArray(question?.options)
        ? question.options.map(String)
        : [],
      answer: String(question?.answer || "").trim(),
      explanation: String(question?.explanation || "").trim(),
      citationIds: Array.isArray(question?.citationIds)
        ? question.citationIds.map(String)
        : [],
      type: question.type,
    })),
  };
};

const quizDraftFailureMessage = (error) => {
  const status = error?.response?.data?.code || error?.response?.status;
  const reason = error?.response?.data?.msg;
  if (status === 403 || status === 404)
    return t("assistant.workspace.draft.denied");
  if (reason === "ASSISTANT_QUIZ_DRAFT_EVIDENCE_REQUIRED")
    return t("assistant.workspace.draft.noEvidence");
  if (reason === "ASSISTANT_QUIZ_DRAFT_OUTPUT_INVALID")
    return t("assistant.workspace.draft.invalidOutput");
  if (status === 503) return t("assistant.workspace.draft.unavailable");
  return t("assistant.workspace.draft.failed");
};

const formatMessage = (content) =>
  sanitizeMarkdown(normalizeDisplayMessage(content));

const assistantEvidence = (message) =>
  Array.isArray(message?.evidence)
    ? message.evidence
    : Array.isArray(message?.sources)
      ? message.sources
      : [];

const openEvidence = (item) => {
  if (item?.valid === false) {
    ElMessage.warning(t("assistant.workspace.evidence.invalid"));
    return;
  }
  const target = buildEvidenceNavigationTarget(item, selectedCourseId.value);
  if (target) {
    router.push(target);
    return;
  }
  ElMessage.warning(t("assistant.workspace.evidence.invalid"));
};

const mergeSession = (session) => {
  if (!session?.id) return;
  const normalized = normalizeSession(session);
  const next = [...sessions.value];
  const index = next.findIndex(
    (item) => String(item?.id) === String(normalized.id),
  );
  if (index >= 0) {
    next[index] = { ...next[index], ...normalized };
  } else {
    next.unshift(normalized);
  }
  sessions.value = sortSessions(next).slice(0, MAX_SESSIONS);
};

const setMemoryItemBusy = (id, value) => {
  memoryItemBusy.value = { ...memoryItemBusy.value, [id]: value };
};

const setMemoryItemError = (id, value) => {
  memoryItemErrors.value = { ...memoryItemErrors.value, [id]: value };
};

const applyMemory = (memory) => {
  const normalized = normalizeMemory(memory);
  if (!normalized.id) return;
  const next = [...memories.value];
  const index = next.findIndex((item) => item.id === normalized.id);
  if (index >= 0) next[index] = { ...next[index], ...normalized };
  else next.unshift(normalized);
  memories.value = next;
};

const removeMemoryLocally = (memory) => {
  memories.value = memories.value.filter((item) => item.id !== memory.id);
};

const savedAssetQueryParams = () => ({
  ...(selectedCourseId.value ? { courseId: selectedCourseId.value } : {}),
});

const loadSavedAssets = async () => {
  if (disposed) return;
  const isCurrentView = captureSavedAssetView();
  const requestId = ++savedAssetLoadRequestId;
  const isCurrent = () =>
    isCurrentView() && requestId === savedAssetLoadRequestId;
  savedAssetLoading.value = true;
  savedAssetError.value = "";
  try {
    const { data } = await listAssistantSavedAssets(savedAssetQueryParams());
    if (!isCurrent()) return;
    savedAssets.value = normalizeSavedAssetList(data?.data ?? data);
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[Assistant] Failed to load saved assets", error);
    savedAssetError.value = "load";
  } finally {
    if (isCurrent()) savedAssetLoading.value = false;
  }
};

const showSavedAssetSuccess = (key) => {
  window.clearTimeout(savedAssetSuccessTimer);
  savedAssetSuccess.value = t(
    `assistant.workspace.savedAssets.messages.${key}`,
  );
  savedAssetSuccessTimer = window.setTimeout(() => {
    if (
      savedAssetSuccess.value ===
      t(`assistant.workspace.savedAssets.messages.${key}`)
    ) {
      savedAssetSuccess.value = "";
    }
  }, 2400);
};

const lastAssistantMessageIndex = computed(
  () =>
    messages.value.findLastIndex?.((item) => item?.role === "assistant") ??
    (() => {
      for (let index = messages.value.length - 1; index >= 0; index -= 1) {
        if (messages.value[index]?.role === "assistant") return index;
      }
      return -1;
    })(),
);

const canSaveAssistantMessage = (message, index) =>
  message?.role === "assistant" &&
  index === lastAssistantMessageIndex.value &&
  Boolean(latestSaveAnchor.value?.requestId) &&
  String(latestSaveAnchor.value?.sessionId) === String(activeSessionId.value) &&
  !isTyping.value;

const currentSaveSelectedText = () =>
  String(lastAssistantMessage.value?.content || "").trim();

const currentSaveTitle = () => {
  const question = lastUserMessage.value?.content?.trim();
  const fallback = t("assistant.workspace.savedAssets.defaultTitle");
  return (question || fallback).slice(0, 120);
};

const saveLatestAssistantAsset = async () => {
  if (disposed || saveAssetBusy.value) return;
  const sessionId = activeSessionId.value;
  const anchor = latestSaveAnchor.value;
  const selectedText = currentSaveSelectedText();
  const title = currentSaveTitle();
  const epoch = turnEpoch.value;
  const isCurrentView = captureSavedAssetView();
  const isCurrent = () =>
    isCurrentView() &&
    epoch === turnEpoch.value &&
    String(activeSessionId.value) === String(sessionId);
  if (!sessionId || !anchor?.requestId || !selectedText) {
    ElMessage.warning(t("assistant.workspace.savedAssets.failClosed"));
    return;
  }
  saveAssetBusy.value = true;
  savedAssetError.value = "";
  try {
    const { data: turnsData } = await listAssistantTurns(sessionId);
    if (!isCurrent()) return;
    const source = resolveLatestPersistedAssetSource({
      turns: turnsData?.data ?? turnsData,
      expectedRequestId: anchor.requestId,
      selectedText,
    });
    if (!source.ok) {
      latestSaveAnchor.value = null;
      ElMessage.warning(t("assistant.workspace.savedAssets.failClosed"));
      return;
    }
    const payload = {
      sourceTurnId: source.turn.id,
      kind: source.kind,
      title,
      selectedText: source.kind === "NOTEBOOK" ? selectedText : null,
    };
    const intentKey = buildSavedAssetIntent({
      sessionId,
      requestId: source.turn.requestId,
      kind: source.kind,
      selectedText: payload.selectedText || "",
    });
    if (!savedAssetIntentKeys.value[intentKey]) {
      savedAssetIntentKeys.value = {
        ...savedAssetIntentKeys.value,
        [intentKey]: intentKey,
      };
    }
    const { data } = await saveAssistantAsset(
      sessionId,
      payload,
      savedAssetIntentKeys.value[intentKey],
    );
    if (!isCurrent()) return;
    savedAssetLoadRequestId += 1;
    savedAssetLoading.value = false;
    const saved = normalizeSavedAssetList([data?.data ?? data])[0];
    if (saved?.id) {
      savedAssets.value = [
        saved,
        ...savedAssets.value.filter((item) => item.id !== saved.id),
      ];
    } else {
      await loadSavedAssets();
      if (!isCurrent()) return;
      const confirmed = savedAssets.value.some(
        (item) =>
          String(item.sourceSessionId) === String(sessionId) &&
          String(item.sourceTurnId) === String(source.turn.id) &&
          item.kind === source.kind &&
          (source.kind !== "NOTEBOOK" || item.selectedText === selectedText),
      );
      if (!confirmed)
        throw new Error("Saved asset persistence could not be confirmed");
    }
    if (!isCurrent()) return;
    showSavedAssetSuccess("saved");
    assistantMotion.saveFeedback(
      messagesContainer.value?.querySelector(
        "[data-save-asset-trigger='true']",
      ),
    );
    ElMessage.success(t("assistant.workspace.savedAssets.messages.saved"));
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[Assistant] Failed to save asset", error);
    savedAssetError.value = "save";
    ElMessage.error(
      error?.response?.data?.msg ||
        t("assistant.workspace.savedAssets.operationFailed"),
    );
  } finally {
    if (isCurrent()) saveAssetBusy.value = false;
  }
};

const memoryQueryParams = () => ({
  scopeType: memoryScope.value.toLowerCase(),
  ...(memoryStatus.value !== "ALL"
    ? { status: memoryStatus.value.toLowerCase() }
    : {}),
  ...(memoryScope.value === "COURSE" && selectedCourseId.value
    ? { courseId: selectedCourseId.value }
    : {}),
});

const loadMemories = async () => {
  if (disposed) return;
  const isCurrentView = captureMemoryView();
  const requestId = ++memoryLoadRequestId;
  const isCurrent = () => isCurrentView() && requestId === memoryLoadRequestId;
  memoryLoading.value = true;
  memoryError.value = "";
  try {
    const { data } = await listAssistantMemories(memoryQueryParams());
    if (!isCurrent()) return;
    const payload = data?.data ?? data;
    const list = Array.isArray(payload)
      ? payload
      : Array.isArray(payload?.items)
        ? payload.items
        : Array.isArray(payload?.records)
          ? payload.records
          : [];
    memories.value = list
      .map(normalizeMemory)
      .filter((item) => item.id)
      .sort(
        (a, b) =>
          new Date(b.updatedAt || b.createdAt || 0) -
          new Date(a.updatedAt || a.createdAt || 0),
      );
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[Assistant] Failed to load memories", error);
    memoryError.value = "load";
  } finally {
    if (isCurrent()) memoryLoading.value = false;
  }
};

const showMemorySuccess = (key) => {
  window.clearTimeout(memorySuccessTimer);
  memorySuccess.value = t(`assistant.workspace.memory.messages.${key}`);
  memorySuccessTimer = window.setTimeout(() => {
    if (memorySuccess.value === t(`assistant.workspace.memory.messages.${key}`))
      memorySuccess.value = "";
  }, 2400);
};

const runMemoryAction = async (memory, action, successKey) => {
  if (
    disposed ||
    !memory?.id ||
    memoryItemBusy.value[memory.id] ||
    memoryClearBusy.value
  )
    return;
  const isCurrent = captureMemoryView();
  setMemoryItemBusy(memory.id, true);
  setMemoryItemError(memory.id, "");
  try {
    const { data } = await action(memory);
    if (!isCurrent()) return;
    memoryLoadRequestId += 1;
    memoryLoading.value = false;
    const payload = data?.data || data;
    if (successKey === "deleted") {
      removeMemoryLocally(memory);
    } else if (payload && typeof payload === "object" && payload.id != null) {
      applyMemory(payload);
    } else {
      await loadMemories();
    }
    if (!isCurrent()) return;
    showMemorySuccess(successKey);
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[Assistant] Memory operation failed", error);
    setMemoryItemError(memory.id, "failed");
    ElMessage.error(t("assistant.workspace.memory.operationFailed"));
  } finally {
    if (isCurrent()) setMemoryItemBusy(memory.id, false);
  }
};

const handleMemoryFilterChange = async ({ scope, status }) => {
  memoryScope.value = scope;
  memoryStatus.value = status;
  await loadMemories();
};

const confirmMemory = (memory) =>
  runMemoryAction(memory, () => confirmAssistantMemory(memory.id), "confirmed");

const disableMemory = (memory) =>
  runMemoryAction(
    memory,
    () => updateAssistantMemoryStatus(memory.id, "deactivated"),
    "disabled",
  );

const enableMemory = (memory) =>
  runMemoryAction(
    memory,
    () => updateAssistantMemoryStatus(memory.id, "active"),
    "enabled",
  );

const editMemory = ({ memory, content }) =>
  runMemoryAction(
    memory,
    () => updateAssistantMemory(memory.id, { content }),
    "saved",
  );

const deleteMemory = async (memory) => {
  if (disposed || !memory?.id) return;
  const isCurrent = captureMemoryView();
  try {
    await ElMessageBox.confirm(
      t("assistant.workspace.memory.deleteDescription", {
        title: memory.content.slice(0, 80),
      }),
      t("assistant.workspace.memory.deleteTitle"),
      {
        confirmButtonText: t("assistant.workspace.memory.deleteConfirm"),
        cancelButtonText: t("assistant.workspace.memory.cancel"),
        type: "warning",
      },
    );
  } catch {
    return;
  }
  if (!isCurrent()) return;
  await runMemoryAction(
    memory,
    () => deleteAssistantMemory(memory.id),
    "deleted",
  );
};

const clearMemories = async () => {
  if (
    disposed ||
    memoryClearBusy.value ||
    Object.values(memoryItemBusy.value).some(Boolean)
  )
    return;
  const isCurrent = captureMemoryView();
  const scope = memoryScope.value;
  const params = {
    scopeType: scope.toLowerCase(),
    ...(scope === "COURSE" && selectedCourseId.value
      ? { courseId: selectedCourseId.value }
      : {}),
  };
  // A course confirmation must never expand into clearing every course.
  if (scope === "COURSE" && !params.courseId) return;
  const count = memories.value.filter(
    (item) => item.scopeType === scope,
  ).length;
  if (!count) return;
  const token = `${scope}:${count}`;
  try {
    const { value } = await ElMessageBox.prompt(
      t("assistant.workspace.memory.clearDescription", { token }),
      t("assistant.workspace.memory.clearTitle"),
      {
        confirmButtonText: t("assistant.workspace.memory.clearConfirm"),
        cancelButtonText: t("assistant.workspace.memory.cancel"),
        inputPattern: new RegExp(
          `^${token.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}$`,
        ),
        inputErrorMessage: t("assistant.workspace.memory.clearMismatch"),
      },
    );
    if (value !== token) return;
  } catch {
    return;
  }
  if (
    !isCurrent() ||
    memoryClearBusy.value ||
    Object.values(memoryItemBusy.value).some(Boolean)
  )
    return;
  memoryClearBusy.value = true;
  memoryError.value = "";
  try {
    await clearAssistantMemories(params);
    if (!isCurrent()) return;
    memoryLoadRequestId += 1;
    memoryLoading.value = false;
    memories.value = memories.value.filter((item) => item.scopeType !== scope);
    showMemorySuccess("cleared");
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[Assistant] Failed to clear memories", error);
    memoryError.value = "clear";
    ElMessage.error(t("assistant.workspace.memory.operationFailed"));
  } finally {
    if (isCurrent()) memoryClearBusy.value = false;
  }
};

const syncActiveSessionLocally = (partial = {}) => {
  if (!activeSessionId.value) return;
  const next = [...sessions.value];
  const index = next.findIndex(
    (item) => String(item?.id) === String(activeSessionId.value),
  );
  if (index < 0) return;
  const current = next[index];
  const messagesValue = partial.messages
    ? normalizeMessagesForStorage(partial.messages)
    : current.messages || [];
  next[index] = {
    ...current,
    ...partial,
    id: current.id,
    courseId:
      partial.courseId ?? current.courseId ?? selectedCourseId.value ?? null,
    title: partial.title ?? current.title,
    updatedAt: new Date().toISOString(),
    messages: messagesValue,
    messageCount: messagesValue.length,
  };
  sessions.value = sortSessions(next).slice(0, MAX_SESSIONS);
};

const saveActiveSession = async (partial = {}) => {
  if (!activeSessionId.value) return;
  const current = sessions.value.find(
    (item) => String(item?.id) === String(activeSessionId.value),
  );
  if (!current) return;
  const payload = {
    courseId:
      partial.courseId ?? current.courseId ?? selectedCourseId.value ?? null,
    title: partial.title ?? current.title,
  };
  if (Object.prototype.hasOwnProperty.call(partial, "messages")) {
    payload.messages = normalizeMessagesForStorage(partial.messages).map(
      (item) => ({
        role: item.role,
        content: item.content,
        timestamp: item.timestamp,
        evidence: item.evidence || [],
      }),
    );
  }
  const account = accountLoadEpoch,
    sessionId = activeSessionId.value,
    courseId = selectedCourseId.value;
  const { data } = await updateAssistantSession(sessionId, payload);
  if (
    disposed ||
    account !== accountLoadEpoch ||
    sessionId !== activeSessionId.value ||
    courseId !== selectedCourseId.value
  )
    return;
  mergeSession(data?.data || data);
};

const renameSession = async (session) => {
  const account = accountLoadEpoch;
  const isCurrent = () => !disposed && account === accountLoadEpoch;
  const currentTitle =
    session?.title || t("assistant.workspace.sessions.newSession");
  try {
    const { value } = await ElMessageBox.prompt(
      t("assistant.workspace.sessions.renameDescription", {
        title: currentTitle,
      }),
      t("assistant.workspace.sessions.renameTitle"),
      {
        confirmButtonText: t("assistant.workspace.sessions.renameConfirm"),
        cancelButtonText: t("common.cancel"),
        inputValue: currentTitle,
        inputPlaceholder: t("assistant.workspace.sessions.renamePlaceholder"),
        closeOnClickModal: false,
        inputValidator: (rawValue) => {
          const trimmed = String(rawValue || "").trim();
          if (!trimmed) return t("assistant.workspace.sessions.renameRequired");
          if (trimmed.length > 120) {
            return t("assistant.workspace.sessions.renameTooLong");
          }
          return true;
        },
      },
    );
    if (!isCurrent()) return;
    const title = String(value || "").trim();
    if (!title || title === currentTitle) return;
    const { data } = await updateAssistantSession(session.id, { title });
    if (!isCurrent()) return;
    // Some compatible deployments return only an acknowledgement or a partial
    // session DTO. Preserve the title the user just confirmed so the rail does
    // not visually revert until a later refresh.
    const updated = normalizeSession({ ...(data?.data || data || {}), title });
    mergeSession(updated);
    if (isCurrentSession(updated.id)) {
      activeSessionId.value = updated.id;
    }
    ElMessage.success(t("assistant.workspace.sessions.renamed"));
  } catch (error) {
    if (
      error === "cancel" ||
      error === "close" ||
      error?.action === "cancel" ||
      error?.action === "close"
    ) {
      return;
    }
    if (!isCurrent()) return;
    console.error("[Assistant] Failed to rename session", error);
    ElMessage.error(t("assistant.workspace.sessions.renameFailed"));
  }
};

const deleteSession = async (session) => {
  const account = accountLoadEpoch;
  const isCurrent = () => !disposed && account === accountLoadEpoch;
  try {
    await ElMessageBox.confirm(
      t("assistant.workspace.sessions.deleteDescription", {
        title: session?.title || t("assistant.workspace.sessions.newSession"),
      }),
      t("assistant.workspace.sessions.deleteTitle"),
      {
        confirmButtonText: t("assistant.workspace.sessions.deleteConfirm"),
        cancelButtonText: t("common.cancel"),
        type: "warning",
      },
    );
  } catch {
    return;
  }
  if (!isCurrent()) return;
  const wasActive = isCurrentSession(session?.id);
  try {
    await deleteAssistantSession(session.id);
    if (!isCurrent()) return;
    sessions.value = sessions.value.filter(
      (item) => String(item?.id) !== String(session.id),
    );
    if (wasActive) {
      invalidateActiveTurnForSession(session.id);
      const nextSession = sessions.value[0] || null;
      if (nextSession?.id) {
        await loadSession(nextSession.id);
      } else {
        activeSessionId.value = null;
        messages.value = [];
        latestSaveAnchor.value = null;
        await syncSessionRoute("");
      }
    } else if (
      normalizeSessionQuery(route.query?.session) === String(session.id)
    ) {
      await syncSessionRoute(activeSessionId.value || "");
    }
    if (isCurrent())
      ElMessage.success(t("assistant.workspace.sessions.deleted"));
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[Assistant] Failed to delete session", error);
    ElMessage.error(t("assistant.workspace.sessions.deleteFailed"));
  }
};

const ensureActiveSession = async (firstUserText = "") => {
  if (activeSessionId.value) return activeSessionId.value;
  const account = accountLoadEpoch,
    epoch = turnEpoch.value,
    courseId = selectedCourseId.value;
  const { data } = await createAssistantSession({
    courseId: courseId ?? null,
    title: buildSessionTitle(firstUserText),
    messages: [],
  });
  if (
    disposed ||
    account !== accountLoadEpoch ||
    epoch !== turnEpoch.value ||
    courseId !== selectedCourseId.value
  )
    return null;
  const session = normalizeSession(data?.data || data);
  mergeSession(session);
  activeSessionId.value = session.id;
  await syncSessionRoute(session.id);
  return session.id;
};

const getCourseDropdownOptions = () =>
  Array.from(
    courseDropdownMenuRef.value?.querySelectorAll(".dropdown-item") || [],
  );

const focusCourseDropdownOption = async (preference = "selected") => {
  await nextTick();
  const options = getCourseDropdownOptions();
  if (!options.length) return;
  let targetIndex = options.findIndex(
    (option) => option.getAttribute("aria-selected") === "true",
  );
  if (preference === "first") targetIndex = 0;
  if (preference === "last") targetIndex = options.length - 1;
  options[Math.max(0, targetIndex)]?.focus();
};

const openCourseDropdown = async (preference = "selected") => {
  showCourseDropdown.value = true;
  await focusCourseDropdownOption(preference);
};

const closeCourseDropdown = async ({ restoreFocus = false } = {}) => {
  if (!showCourseDropdown.value) return;
  showCourseDropdown.value = false;
  if (restoreFocus) {
    await nextTick();
    courseDropdownTriggerRef.value?.focus();
  }
};

const toggleCourseDropdown = () => {
  if (showCourseDropdown.value) {
    void closeCourseDropdown({ restoreFocus: false });
    return;
  }
  void openCourseDropdown("selected");
};

const handleCourseTriggerKeydown = (event) => {
  if (event.key === "ArrowDown" || event.key === "ArrowUp") {
    event.preventDefault();
    void openCourseDropdown(event.key === "ArrowUp" ? "last" : "selected");
  } else if (event.key === "Escape" && showCourseDropdown.value) {
    event.preventDefault();
    void closeCourseDropdown({ restoreFocus: true });
  }
};

const handleCourseMenuKeydown = (event) => {
  const options = getCourseDropdownOptions();
  if (!options.length) return;
  const currentIndex = Math.max(0, options.indexOf(document.activeElement));
  let nextIndex = null;
  if (event.key === "ArrowDown")
    nextIndex = (currentIndex + 1) % options.length;
  if (event.key === "ArrowUp")
    nextIndex = (currentIndex - 1 + options.length) % options.length;
  if (event.key === "Home") nextIndex = 0;
  if (event.key === "End") nextIndex = options.length - 1;
  if (event.key === "Escape") {
    event.preventDefault();
    void closeCourseDropdown({ restoreFocus: true });
    return;
  }
  if (nextIndex == null) return;
  event.preventDefault();
  options[nextIndex]?.focus();
};

const handleCourseDropdownFocusout = (event) => {
  const nextTarget = event.relatedTarget;
  if (nextTarget && event.currentTarget.contains(nextTarget)) return;
  void closeCourseDropdown({ restoreFocus: false });
};

const selectCourse = async (id) => {
  // A user course choice supersedes an earlier session/initial restore read.
  loadSessionRequestId.value += 1;
  const account = accountLoadEpoch,
    sessionId = activeSessionId.value;
  const isCurrent = () =>
    !disposed &&
    account === accountLoadEpoch &&
    id === selectedCourseId.value &&
    sessionId === activeSessionId.value;
  if (id !== selectedCourseId.value) invalidateActiveTurn();
  selectedCourseId.value = id;
  syncActiveSessionLocally({ courseId: id });
  await closeCourseDropdown({ restoreFocus: true });
  if (!isCurrent()) return;
  await loadSavedAssets();
  if (!isCurrent()) return;
  if (memoryScope.value === "COURSE") await loadMemories();
  if (!isCurrent() || !activeSessionId.value) return;
  syncActiveSessionLocally({ courseId: id });
  try {
    await saveActiveSession({ courseId: id });
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[Assistant] Failed to update session course", error);
  }
};

const scrollToBottom = () =>
  nextTick(() => {
    if (messagesContainer.value)
      messagesContainer.value.scrollTop = messagesContainer.value.scrollHeight;
  });

const animateMessageAt = async (index, role) => {
  await nextTick();
  assistantMotion.messageEnter(
    messagesContainer.value?.querySelector(`[data-message-index="${index}"]`),
    { role },
  );
};

const preparingMessage = ref(false);

let preparationEpoch = 0;

const sendMessage = async () => {
  const text = inputText.value.trim();
  if (
    !text ||
    isTyping.value ||
    preparingMessage.value ||
    coursesUnavailable.value
  )
    return;
  if (!selectedCourseId.value) {
    ElMessage.warning(t("assistant.workspace.messages.selectCourse"));
    return;
  }
  const isCurrentMemoryView = captureMemoryView();
  const account = accountLoadEpoch,
    requestCourseId = selectedCourseId.value;
  const requestMode = draftMode.value;
  const requestCount = draftCount.value;
  const preparation = ++preparationEpoch;
  preparingMessage.value = true;
  let requestSessionId;
  try {
    requestSessionId = await ensureActiveSession(text);
  } catch {
    if (!disposed && account === accountLoadEpoch)
      ElMessage.error(t("assistant.workspace.messages.sessionCreateFailed"));
    return;
  } finally {
    if (preparation === preparationEpoch) preparingMessage.value = false;
  }
  if (
    disposed ||
    account !== accountLoadEpoch ||
    requestCourseId !== selectedCourseId.value ||
    !isCurrentSession(requestSessionId)
  )
    return;
  invalidateActiveTurn();
  const requestTurnId = createAssistantTurnId();
  const requestEpoch = nextTurnEpoch();
  const requestToken = createAssistantTurnToken({
    requestTurnId,
    sessionId: requestSessionId,
    epoch: requestEpoch,
  });
  if (!requestToken) return;
  activeTurnId.value = requestTurnId;
  activeTurnSessionId.value = requestSessionId;
  activeTurnToken.value = requestToken;
  isTyping.value = true;
  messages.value.push({
    role: "user",
    content: text,
    timestamp: new Date().toISOString(),
  });
  const userMessageIndex = messages.value.length - 1;
  inputText.value = "";
  if (inputRef.value?.textarea) inputRef.value.textarea.style.height = "auto";
  await animateMessageAt(userMessageIndex, "user");
  if (!isCurrentTurnToken(requestToken, requestSessionId)) return;
  const currentSession = sessions.value.find(
    (item) => String(item?.id) === String(requestSessionId),
  );
  const shouldUpdateTitle =
    !currentSession?.title ||
    currentSession.title === t("assistant.workspace.sessions.newSession");
  syncActiveSessionLocally({
    ...(shouldUpdateTitle ? { title: buildSessionTitle(text) } : {}),
    messages: messages.value,
  });
  try {
    if (!isCurrentTurnToken(requestToken, requestSessionId)) return;
    await saveActiveSession({
      ...(shouldUpdateTitle ? { title: buildSessionTitle(text) } : {}),
    });
  } catch (error) {
    console.error("[Assistant] Failed to persist user message", error);
  }
  if (!isCurrentTurnToken(requestToken, requestSessionId)) return;
  scrollToBottom();
  try {
    const history = messages.value
      .slice(0, -1)
      .slice(-10)
      .map((item) => ({ role: item.role, text: item.content }));
    const mergedReferences = [
      ...(pinnedRefs.value || []).map((r) => ({ ...r, pinned: true })),
      ...(turnRefs.value || []).map((r) => ({ ...r, pinned: false })),
    ];
    let response = null;
    let draft = null;
    const canStream =
      !requestMode &&
      !(
        typeof sendAssistantChat === "function" &&
        sendAssistantChat.mock &&
        !streamAssistantChat?.mock
      );

    if (canStream) {
      abortActiveStream();
      const streamController = new AbortController();
      activeStreamController = streamController;
      let streamMsg = null;
      let receivedAnyDelta = false;
      try {
        const donePayload = await streamAssistantChat(
          {
            courseId: requestCourseId,
            message: text,
            history,
            sessionId: requestSessionId ? Number(requestSessionId) : null,
            turnId: requestTurnId,
            ...(mergedReferences.length ? { references: mergedReferences } : {}),
          },
          {
            signal: streamController.signal,
            onEvent: (eventName, payload) => {
              if (!isCurrentTurnToken(requestToken, requestSessionId)) return;
              if (eventName === "delta" && payload?.delta != null) {
                receivedAnyDelta = true;
                if (!streamMsg) {
                  messages.value.push({
                    role: "assistant",
                    content: "",
                    timestamp: new Date().toISOString(),
                    evidence: [],
                    streaming: true,
                    turnRequestId: requestTurnId,
                  });
                  streamMsg = messages.value[messages.value.length - 1];
                }
                streamMsg.content += String(payload.delta);
                scrollToBottom();
              } else if (eventName === "evidence" && Array.isArray(payload?.evidence)) {
                if (streamMsg) {
                  streamMsg.evidence = payload.evidence;
                }
              } else if (eventName === "done" && payload) {
                response = payload;
              }
            },
          },
        );
        if (donePayload && !response) response = donePayload;
        if (streamMsg) {
          streamMsg.streaming = false;
          if (response) {
            streamMsg.content = response.answer || streamMsg.content;
            streamMsg.evidence = Array.isArray(response.evidence)
              ? response.evidence
              : response.sources || streamMsg.evidence || [];
            streamMsg.finishReason = response.finishReason || "stop";
            streamMsg.truncated =
              Boolean(response.truncated) || response.finishReason === "length";
            if (response.turnId != null) streamMsg.turnId = response.turnId;
          }
          if (!isCurrentTurnToken(requestToken, requestSessionId)) return;
          if (!requestMode && turnRefs.value.length) turnRefs.value = [];
          const returnedMemories = Array.isArray(response?.memorySuggestions)
            ? response.memorySuggestions
            : [];
          if (isCurrentMemoryView()) returnedMemories.forEach(applyMemory);
          latestSaveAnchor.value = {
            sessionId: requestSessionId,
            requestId: requestTurnId,
          };
          syncActiveSessionLocally({ messages: messages.value });
          return;
        }
      } catch (streamError) {
        if (streamError?.name === "AbortError" || streamController.signal.aborted) {
          return;
        }
        if (receivedAnyDelta && streamMsg) {
          streamMsg.streaming = false;
          throw streamError;
        }
        // Fallback smoothly to synchronous /chat if SSE failed before first delta
      } finally {
        if (activeStreamController === streamController) {
          activeStreamController = null;
        }
      }
    }

    const { data } = requestMode
      ? await generateAssistantQuizDraft(requestSessionId, {
          requestId: requestTurnId,
          courseId: requestCourseId,
          topic: text,
          count: requestCount,
        })
      : await sendAssistantChat({
          courseId: requestCourseId,
          message: text,
          history,
          sessionId: requestSessionId ? Number(requestSessionId) : null,
          turnId: requestTurnId,
          ...(mergedReferences.length ? { references: mergedReferences } : {}),
        });
    if (!requestMode && turnRefs.value.length) {
      turnRefs.value = [];
    }
    response = data.data || {};
    if (!isCurrentTurnToken(requestToken, requestSessionId)) return;
    draft = requestMode ? normalizeQuizDraft(response) : null;
    if (
      requestMode &&
      (!draft ||
        String(draft.courseId) !== String(requestCourseId) ||
        response.status !== "PERSISTED" ||
        response.requestId !== requestTurnId ||
        !Number.isInteger(response.turnId) ||
        response.turnId < 1)
    ) {
      throw new Error(t("assistant.workspace.draft.failed"));
    }
    messages.value.push({
      role: "assistant",
      ...(draft ? { draft, turnId: response.turnId } : {}),
      content:
        response.answer || t("assistant.workspace.messages.answerFallback"),
      timestamp: new Date().toISOString(),
      turnRequestId: requestTurnId,
      finishReason: response.finishReason || "stop",
      truncated:
        Boolean(response.truncated) || response.finishReason === "length",
      evidence: Array.isArray(response.evidence)
        ? response.evidence
        : response.sources || [],
    });
    await animateMessageAt(messages.value.length - 1, "assistant");
    if (!isCurrentTurnToken(requestToken, requestSessionId)) return;
    const returnedMemories = Array.isArray(response.memories)
      ? response.memories
      : Array.isArray(response.memorySuggestions)
        ? response.memorySuggestions
        : [];
    if (isCurrentMemoryView()) returnedMemories.forEach(applyMemory);
    latestSaveAnchor.value = {
      sessionId: requestSessionId,
      requestId: requestTurnId,
    };
    syncActiveSessionLocally({ messages: messages.value });
  } catch (e) {
    if (!isCurrentTurnToken(requestToken, requestSessionId)) {
      return;
    }
    console.error("Chat error:", e);
    const backendMessage = requestMode
      ? quizDraftFailureMessage(e)
      : e?.response?.data?.msg ||
        t("assistant.workspace.messages.errorFallback");
    messages.value.push({
      role: "assistant",
      content: backendMessage,
      timestamp: new Date().toISOString(),
      evidence: [],
    });
    latestSaveAnchor.value = null;
    await animateMessageAt(messages.value.length - 1, "assistant");
    if (!isCurrentTurnToken(requestToken, requestSessionId)) return;
    syncActiveSessionLocally({ messages: messages.value });
    ElMessage.error(backendMessage);
  } finally {
    if (
      shouldCleanActiveTurn({
        activeSessionId: activeSessionId.value,
        activeToken: activeTurnToken.value,
        currentEpoch: turnEpoch.value,
        requestSessionId,
        requestToken,
      })
    ) {
      activeTurnId.value = null;
      activeTurnSessionId.value = null;
      activeTurnToken.value = null;
      isTyping.value = false;
    }
    scrollToBottom();
  }
};

const stopMessage = async () => {
  const account = accountLoadEpoch;
  const isCurrent = () => !disposed && account === accountLoadEpoch;
  const sessionId = activeSessionId.value;
  const requestTurnId = activeTurnId.value;
  const requestSessionId = activeTurnSessionId.value;
  const requestToken = activeTurnToken.value;
  if (
    !sessionId ||
    !requestTurnId ||
    !requestSessionId ||
    !requestToken ||
    String(sessionId) !== String(requestSessionId)
  ) {
    return;
  }
  stopAssistantTurnToken(requestToken);
  abortActiveStream();
  activeTurnToken.value = null;
  activeTurnId.value = null;
  activeTurnSessionId.value = null;
  isTyping.value = false;
  try {
    await stopAssistantTurn(sessionId, requestTurnId);
    if (!isCurrent()) return;
    ElMessage.info(t("assistant.workspace.messages.stopped"));
  } catch (error) {
    if (!isCurrent()) return;
    ElMessage.error(
      error?.response?.data?.msg ||
        t("assistant.workspace.messages.stopFailed"),
    );
  }
};

const sendQuickPrompt = (prompt) => {
  inputText.value = prompt;
  sendMessage();
};

const clearHistory = async () => {
  const account = accountLoadEpoch;
  const sessionId = activeSessionId.value;
  const isCurrent = () =>
    !disposed &&
    account === accountLoadEpoch &&
    sessionId === activeSessionId.value;
  invalidateActiveTurnForSession(sessionId);
  messages.value = [];
  latestSaveAnchor.value = null;
  syncActiveSessionLocally({ messages: [] });
  try {
    await saveActiveSession({ messages: [] });
    if (!isCurrent()) return;
    ElMessage.success(t("assistant.workspace.messages.cleared"));
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[Assistant] Failed to clear remote history", error);
    ElMessage.error(t("assistant.workspace.messages.sessionSyncFailed"));
  }
};

const creatingSession = ref(false);

const startNewSession = async () => {
  if (creatingSession.value) return;
  loadSessionRequestId.value += 1;
  invalidateActiveTurn();
  const account = accountLoadEpoch,
    epoch = turnEpoch.value,
    courseId = selectedCourseId.value;
  const isCurrent = () =>
    !disposed &&
    account === accountLoadEpoch &&
    epoch === turnEpoch.value &&
    courseId === selectedCourseId.value;
  creatingSession.value = true;
  messages.value = [];
  latestSaveAnchor.value = null;
  try {
    const { data } = await createAssistantSession({
      courseId: selectedCourseId.value ?? null,
      title: t("assistant.workspace.sessions.newSession"),
      messages: [],
    });
    if (!isCurrent()) return;
    const session = normalizeSession(data?.data || data);
    sessionsUnavailable.value = false;
    mergeSession(session);
    activeSessionId.value = session.id;
    await syncSessionRoute(session.id);
    syncVisibleTurnState();
  } catch (error) {
    if (!isCurrent()) return;
    console.error("[Assistant] Failed to create session", error);
    ElMessage.error(t("assistant.workspace.messages.sessionCreateFailed"));
  } finally {
    if (account === accountLoadEpoch) creatingSession.value = false;
  }
};

const loadSession = async (id, scope = accountLoadEpoch) => {
  if (disposed) return;
  invalidateActiveTurn();
  const requestId = loadSessionRequestId.value + 1;
  loadSessionRequestId.value = requestId;
  try {
    const { data } = await getAssistantSession(id);
    if (
      disposed ||
      scope !== accountLoadEpoch ||
      loadSessionRequestId.value !== requestId
    )
      return;
    const session = normalizeSession(data?.data || data);
    mergeSession(session);
    activeSessionId.value = session.id;
    syncVisibleTurnState();
    selectedCourseId.value = session.courseId ?? selectedCourseId.value;
    messages.value = normalizeMessagesForStorage(session.messages);
    pinnedRefs.value = Array.isArray(session.pinnedRefs)
      ? session.pinnedRefs.map((r) => ({ ...r, pinned: true }))
      : [];
    turnRefs.value = [];
    latestSaveAnchor.value = null;
    try {
      const { data: turnData } = await listAssistantTurns(id);
      if (
        disposed ||
        scope !== accountLoadEpoch ||
        loadSessionRequestId.value !== requestId ||
        String(activeSessionId.value) !== String(id)
      )
        return;
      const turns = Array.isArray(turnData?.data)
        ? turnData.data
        : Array.isArray(turnData)
          ? turnData
          : [];
      const persisted = new Map(
        turns
          .filter(
            (turn) =>
              turn.status === "PERSISTED" &&
              String(turn.sessionId) === String(id),
          )
          .map((turn) => [String(turn.id), turn]),
      );
      for (const message of messages.value) {
        if (message.role !== "assistant" || message.turnId == null) continue;
        const turn = persisted.get(String(message.turnId));
        if (!turn) continue;
        if (turn.requestId) message.turnRequestId = turn.requestId;
        if (turn.finishReason) {
          message.finishReason = turn.finishReason;
          message.truncated = turn.finishReason === "length";
        }
        let payload;
        try {
          payload =
            typeof turn.resultPayload === "string"
              ? JSON.parse(turn.resultPayload)
              : turn.resultPayload;
        } catch {
          continue;
        }
        const draft = normalizeQuizDraft(payload);
        if (draft && String(draft.courseId) === String(session.courseId)) {
          const currentEvidence = new Map(
            assistantEvidence(message).map((item) => [item.evidenceId, item]),
          );
          draft.evidence = draft.evidence.map((item) => {
            const current = currentEvidence.get(item.evidenceId);
            return current
              ? {
                  ...item,
                  valid: current.valid,
                  invalidReason:
                    current.valid === false
                      ? t("assistant.workspace.evidence.invalid")
                      : current.invalidReason,
                }
              : {
                  ...item,
                  valid: false,
                  invalidReason: t("assistant.workspace.evidence.invalid"),
                };
          });
          message.draft = draft;
          message.evidence = draft.evidence;
        }
      }
      const last = messages.value.at(-1);
      const latest = turns.filter((turn) => turn.status === "PERSISTED").at(-1);
      if (
        last?.role === "assistant" &&
        last.turnId != null &&
        latest &&
        String(last.turnId) === String(latest.id) &&
        persisted.has(String(latest.id))
      ) {
        latestSaveAnchor.value = { sessionId: id, requestId: latest.requestId };
      }
      const runningTurn = turns.find(
        (tItem) =>
          tItem.status === "RUNNING" &&
          String(tItem.sessionId) === String(id) &&
          tItem.requestId,
      );
      if (runningTurn && !(listAssistantTurns?.mock && !resumeAssistantTurn?.mock)) {
        void resumeRunningSessionTurn(id, runningTurn, scope);
      }
    } catch (error) {
      if (
        disposed ||
        scope !== accountLoadEpoch ||
        loadSessionRequestId.value !== requestId
      )
        return;
      // A missing source read leaves the transcript readable, but never saveable.
      latestSaveAnchor.value = null;
      console.warn("[Assistant] Failed to restore turn sources", error);
    }
    await loadSavedAssets();
    if (
      disposed ||
      scope !== accountLoadEpoch ||
      loadSessionRequestId.value !== requestId
    )
      return;
    await loadMemories();
    if (
      disposed ||
      scope !== accountLoadEpoch ||
      loadSessionRequestId.value !== requestId
    )
      return;
    await syncSessionRoute(session.id);
    scrollToBottom();
    return session;
  } catch (error) {
    if (
      disposed ||
      scope !== accountLoadEpoch ||
      loadSessionRequestId.value !== requestId
    )
      return;
    console.error("[Assistant] Failed to load session", error);
    ElMessage.error(t("assistant.workspace.messages.sessionLoadFailed"));
    return null;
  }
};

const loadSessions = async (scope = accountLoadEpoch) => {
  try {
    const { data } = await listAssistantSessions();
    if (scope !== accountLoadEpoch) return;
    const list = Array.isArray(data?.data)
      ? data.data
      : Array.isArray(data)
        ? data
        : [];
    sessionsUnavailable.value = false;
    const fallbackTimestamp = new Date().toISOString();
    sessions.value = sortSessions(
      list
        .map((item) => normalizeSession(item, fallbackTimestamp))
        .filter((item) => item && item.id),
    ).slice(0, MAX_SESSIONS);
  } catch (error) {
    if (scope !== accountLoadEpoch) return;
    console.error("[Assistant] Failed to load sessions", error);
    sessionsUnavailable.value = true;
    sessions.value = [];
  }
};

const restoreActiveSession = async (scope = accountLoadEpoch) => {
  const requestedSessionId = normalizeSessionQuery(route.query?.session);
  if (requestedSessionId) {
    const loaded = await loadSession(requestedSessionId, scope);
    if (loaded) return loaded;
  }
  if (sessions.value.length) {
    return loadSession(sessions.value[0].id, scope);
  }
  activeSessionId.value = null;
  messages.value = [];
  latestSaveAnchor.value = null;
  await syncSessionRoute("");
  return null;
};

const coursesUnavailable = ref(false);

const coursesLoading = ref(false);

const retryCourses = () => loadCourses();

const loadCourses = async (scope = accountLoadEpoch) => {
  coursesLoading.value = true;
  try {
    const { data } = await http.get("/enrollments", { timeout: 10000 });
    if (disposed || scope !== accountLoadEpoch) return;
    if (!Array.isArray(data?.data))
      throw new Error("Invalid enrollment response");
    coursesUnavailable.value = false;
    courses.value = data.data;
    if (!courses.value.length) {
      selectedCourseId.value = null;
      return;
    }
    const exists =
      selectedCourseId.value &&
      courses.value.some((item) => item.id === selectedCourseId.value);
    if (!exists) selectedCourseId.value = courses.value[0].id;
    await loadSavedAssets();
    if (scope !== accountLoadEpoch) return;
    if (memoryScope.value === "COURSE") await loadMemories();
  } catch (e) {
    if (disposed || scope !== accountLoadEpoch) return;
    coursesUnavailable.value = true;
    courses.value = [];
    selectedCourseId.value = null;
    console.error("Failed to load courses:", e);
  } finally {
    if (!disposed && scope === accountLoadEpoch) coursesLoading.value = false;
  }
};

const closeDropdown = (event) => {
  if (!event.target.closest(".course-dropdown")) {
    void closeCourseDropdown({ restoreFocus: false });
  }
};

const refreshAccountScope = async () => {
  const scope = ++accountLoadEpoch;
  invalidateActiveTurn();
  const restoreRequestId = ++loadSessionRequestId.value;
  courses.value = [];
  coursesUnavailable.value = false;
  coursesLoading.value = false;
  creatingSession.value = false;
  sessions.value = [];
  selectedCourseId.value = null;
  activeSessionId.value = null;
  messages.value = [];
  latestSaveAnchor.value = null;
  draftMode.value = false;
  draftCount.value = 3;
  await loadCourses(scope);
  if (
    disposed ||
    scope !== accountLoadEpoch ||
    restoreRequestId !== loadSessionRequestId.value
  )
    return;
  await loadSessions(scope);
  if (
    disposed ||
    scope !== accountLoadEpoch ||
    restoreRequestId !== loadSessionRequestId.value
  )
    return;
  await restoreActiveSession(scope);
  if (disposed || scope !== accountLoadEpoch) return;
  await loadSavedAssets();
  if (disposed || scope !== accountLoadEpoch) return;
  await loadMemories();
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => Boolean(auth.token),
  ],
  (next, previous) => {
    if (!previous || next.join(":") === previous.join(":")) return;
    void refreshAccountScope();
  },
  { flush: "sync" },
);

watch(
  [
    selectedCourseId,
    memoryScope,
    memoryStatus,
    () => auth.profile?.id,
    () => Boolean(auth.token),
  ],
  () => {
    memoryViewEpoch += 1;
    memories.value = [];
    memoryLoading.value = false;
    memoryError.value = "";
    memorySuccess.value = "";
    memoryClearBusy.value = false;
    memoryItemBusy.value = {};
    memoryItemErrors.value = {};
    window.clearTimeout(memorySuccessTimer);
  },
  { flush: "sync" },
);

watch(
  [selectedCourseId, () => auth.profile?.id, () => Boolean(auth.token)],
  () => {
    savedAssetViewEpoch += 1;
    savedAssets.value = [];
    savedAssetLoading.value = false;
    savedAssetError.value = "";
    savedAssetSuccess.value = "";
    window.clearTimeout(savedAssetSuccessTimer);
  },
  { flush: "sync" },
);

watch(
  [
    turnEpoch,
    activeSessionId,
    selectedCourseId,
    () => auth.profile?.id,
    () => Boolean(auth.token),
  ],
  () => {
    saveAssetBusy.value = false;
    savedAssetError.value = "";
    savedAssetSuccess.value = "";
    window.clearTimeout(savedAssetSuccessTimer);
  },
  { flush: "sync" },
);

watch(
  () => normalizeSessionQuery(route.query?.session),
  async (sessionId, previousSessionId) => {
    if (!sessionId || sessionId === previousSessionId) return;
    if (String(activeSessionId.value || "") === sessionId) return;
    await loadSession(sessionId);
  },
);

watch(
  [
    () => route.path,
    selectedCourseId,
    () => auth.accountRevision,
    () => auth.profile?.id,
  ],
  resetComposerViewport,
  { flush: "sync" },
);

watch(
  () => normalizeSessionQuery(route.query?.session),
  (sessionId, previousSessionId) => {
    cancelComposerViewportFrame();
    // First send assigns the current editor a server-created session, not a new editor.
    if (
      preparingMessage.value &&
      !previousSessionId &&
      sessionId &&
      sessionId === String(activeSessionId.value) &&
      composerShellRef.value?.contains(document.activeElement)
    )
      return;
    resetComposerViewport();
  },
  { flush: "sync" },
);

watch(
  isTyping,
  () => {
    if (composerViewportReduced) queueComposerVisibility();
  },
  { flush: "post" },
);

onMounted(async () => {
  window.addEventListener("resize", keepFocusedComposerVisible);
  composerViewport?.addEventListener("resize", keepFocusedComposerVisible);
  await refreshAccountScope();
  if (disposed) return;
  document.addEventListener("click", closeDropdown);
});

onUnmounted(() => {
  disposed = true;
  abortActiveStream();
  resetComposerViewport();
  window.removeEventListener("resize", keepFocusedComposerVisible);
  composerViewport?.removeEventListener("resize", keepFocusedComposerVisible);
  window.clearTimeout(memorySuccessTimer);
  window.clearTimeout(savedAssetSuccessTimer);
  document.removeEventListener("click", closeDropdown);
});

const syncPinnedRefsToServer = async (nextPinned) => {
  if (!activeSessionId.value) return;
  try {
    const { data } = await updateAssistantSessionPinnedRefs(
      activeSessionId.value,
      nextPinned,
    );
    const saved = Array.isArray(data?.data) ? data.data : nextPinned;
    pinnedRefs.value = saved.map((r) => ({ ...r, pinned: true }));
  } catch (error) {
    ElMessage.error(
      error?.response?.data?.msg ||
        t("assistant.workspace.references.pinFailed"),
    );
  }
};

const attachReference = async (item) => {
  const key = `${item.type}:${item.refId}`;
  const total = pinnedRefs.value.length + turnRefs.value.length;
  if (total >= 5) {
    ElMessage.warning(t("assistant.workspace.references.maxReached"));
    return;
  }
  if (item.pinned) {
    turnRefs.value = turnRefs.value.filter(
      (r) => `${r.type}:${r.refId}` !== key,
    );
    if (!pinnedRefs.value.some((r) => `${r.type}:${r.refId}` === key)) {
      const next = [...pinnedRefs.value, { ...item, pinned: true }];
      pinnedRefs.value = next;
      await syncPinnedRefsToServer(next);
    }
  } else if (
    !turnRefs.value.some((r) => `${r.type}:${r.refId}` === key) &&
    !pinnedRefs.value.some((r) => `${r.type}:${r.refId}` === key)
  ) {
    turnRefs.value = [...turnRefs.value, { ...item, pinned: false }];
  }
};

const togglePinReference = async (chip) => {
  const key = `${chip.type}:${chip.refId}`;
  if (chip.pinned) {
    const nextPinned = pinnedRefs.value.filter(
      (r) => `${r.type}:${r.refId}` !== key,
    );
    pinnedRefs.value = nextPinned;
    turnRefs.value = [...turnRefs.value, { ...chip, pinned: false }];
    await syncPinnedRefsToServer(nextPinned);
  } else {
    turnRefs.value = turnRefs.value.filter(
      (r) => `${r.type}:${r.refId}` !== key,
    );
    const nextPinned = [...pinnedRefs.value, { ...chip, pinned: true }];
    pinnedRefs.value = nextPinned;
    await syncPinnedRefsToServer(nextPinned);
  }
};

const removeReference = async (chip) => {
  const key = `${chip.type}:${chip.refId}`;
  if (chip.pinned) {
    const nextPinned = pinnedRefs.value.filter(
      (r) => `${r.type}:${r.refId}` !== key,
    );
    pinnedRefs.value = nextPinned;
    await syncPinnedRefsToServer(nextPinned);
  } else {
    turnRefs.value = turnRefs.value.filter(
      (r) => `${r.type}:${r.refId}` !== key,
    );
  }
};

const loadTrashedSessions = async () => {
  trashedSessionsLoading.value = true;
  try {
    const { data } = await listTrashedAssistantSessions();
    const list = Array.isArray(data?.data) ? data.data : [];
    trashedSessions.value = list.map((item) => normalizeSession(item));
  } catch (error) {
    console.warn("[Assistant] Failed to load trashed sessions", error);
  } finally {
    trashedSessionsLoading.value = false;
  }
};

const switchSessionViewMode = async (mode) => {
  sessionViewMode.value = mode === "trash" ? "trash" : "active";
  if (sessionViewMode.value === "trash") {
    await loadTrashedSessions();
  }
};

const restoreTrashedSession = async (session) => {
  try {
    await restoreAssistantSession(session.id);
    trashedSessions.value = trashedSessions.value.filter(
      (s) => String(s.id) !== String(session.id),
    );
    await loadSessions();
    ElMessage.success(t("assistant.workspace.recycleBin.restored"));
  } catch {
    ElMessage.error(t("assistant.workspace.recycleBin.restoreFailed"));
  }
};

const permanentlyDeleteTrashedSession = async (session) => {
  try {
    await ElMessageBox.confirm(
      t("assistant.workspace.recycleBin.permanentDeleteConfirm", {
        title: session.title || t("assistant.workspace.sessions.newSession"),
      }),
      t("assistant.workspace.recycleBin.permanentDeleteTitle"),
      {
        type: "warning",
        confirmButtonText: t("assistant.workspace.recycleBin.permanentDelete"),
        cancelButtonText: t("common.cancel"),
      },
    );
    await permanentlyDeleteAssistantSession(session.id);
    trashedSessions.value = trashedSessions.value.filter(
      (s) => String(s.id) !== String(session.id),
    );
    ElMessage.success(t("assistant.workspace.recycleBin.permanentlyDeleted"));
  } catch (error) {
    if (error === "cancel" || error === "close") return;
    ElMessage.error(t("assistant.workspace.recycleBin.permanentDeleteFailed"));
  }
};

const loadTrashedSavedAssets = async () => {
  trashedSavedAssetsLoading.value = true;
  try {
    const { data } = await listTrashedAssistantSavedAssets();
    trashedSavedAssets.value = Array.isArray(data?.data) ? data.data : [];
  } catch {
    trashedSavedAssets.value = [];
  } finally {
    trashedSavedAssetsLoading.value = false;
  }
};

const switchSavedAssetViewMode = async (mode) => {
  savedAssetViewMode.value = mode === "trash" ? "trash" : "active";
  if (savedAssetViewMode.value === "trash") {
    await loadTrashedSavedAssets();
  } else {
    await loadSavedAssets();
  }
};

const softDeleteSavedAssetItem = async (asset) => {
  try {
    await softDeleteAssistantSavedAsset(asset.id);
    savedAssets.value = savedAssets.value.filter(
      (item) => String(item.id) !== String(asset.id),
    );
    ElMessage.success(t("assistant.workspace.recycleBin.movedToTrash"));
  } catch {
    ElMessage.error(t("assistant.workspace.recycleBin.deleteFailed"));
  }
};

const restoreSavedAssetItem = async (asset) => {
  try {
    await restoreAssistantSavedAsset(asset.id);
    trashedSavedAssets.value = trashedSavedAssets.value.filter(
      (item) => String(item.id) !== String(asset.id),
    );
    await loadSavedAssets();
    ElMessage.success(t("assistant.workspace.recycleBin.restored"));
  } catch {
    ElMessage.error(t("assistant.workspace.recycleBin.restoreFailed"));
  }
};

const permanentlyDeleteSavedAssetItem = async (asset) => {
  try {
    await ElMessageBox.confirm(
      t("assistant.workspace.recycleBin.permanentDeleteConfirm", {
        title: asset.title || "",
      }),
      t("assistant.workspace.recycleBin.permanentDeleteTitle"),
      {
        type: "warning",
        confirmButtonText: t("assistant.workspace.recycleBin.permanentDelete"),
        cancelButtonText: t("common.cancel"),
      },
    );
    await permanentlyDeleteAssistantSavedAsset(asset.id);
    trashedSavedAssets.value = trashedSavedAssets.value.filter(
      (item) => String(item.id) !== String(asset.id),
    );
    ElMessage.success(t("assistant.workspace.recycleBin.permanentlyDeleted"));
  } catch (error) {
    if (error === "cancel" || error === "close") return;
    ElMessage.error(t("assistant.workspace.recycleBin.permanentDeleteFailed"));
  }
};

const resumeRunningSessionTurn = async (sessionId, turn, scope) => {
  if (disposed || scope !== accountLoadEpoch || !turn?.requestId) return;
  const epoch = nextTurnEpoch();
  const requestToken = createAssistantTurnToken({
    requestTurnId: turn.requestId,
    sessionId,
    epoch,
  });
  activeTurnId.value = turn.requestId;
  activeTurnSessionId.value = sessionId;
  activeTurnToken.value = requestToken;
  isTyping.value = true;
  abortActiveStream();
  const controller = new AbortController();
  activeStreamController = controller;
  if (turn.question && !messages.value.some((m) => m.role === "user" && m.content === turn.question)) {
    messages.value.push({
      role: "user",
      content: turn.question,
      timestamp: toIso(turn.createdAt) || new Date().toISOString(),
    });
  }
  const resumeMsg = {
    role: "assistant",
    content: turn.partialContent || "",
    timestamp: new Date().toISOString(),
    evidence: [],
    streaming: true,
    turnRequestId: turn.requestId,
  };
  messages.value.push(resumeMsg);
  const msgIdx = messages.value.length - 1;
  try {
    await resumeAssistantTurn(sessionId, turn.requestId, {
      signal: controller.signal,
      onEvent: (eventName, payload) => {
        if (!isCurrentTurnToken(requestToken, sessionId)) return;
        const target = messages.value[msgIdx];
        if (!target) return;
        if (eventName === "partial" && payload) {
          if (payload.partialContent) target.content = payload.partialContent;
          if (Array.isArray(payload.evidence)) target.evidence = payload.evidence;
        } else if (eventName === "delta" && payload?.delta != null) {
          target.content += String(payload.delta);
        } else if (eventName === "evidence" && Array.isArray(payload?.evidence)) {
          target.evidence = payload.evidence;
        } else if (eventName === "done" && payload) {
          target.streaming = false;
          target.content = payload.answer || target.content;
          target.evidence = Array.isArray(payload.evidence) ? payload.evidence : target.evidence;
          target.finishReason = payload.finishReason || "stop";
          target.truncated = Boolean(payload.truncated) || payload.finishReason === "length";
          if (payload.turnId != null) target.turnId = payload.turnId;
        } else if (eventName === "stopped") {
          target.streaming = false;
        }
        scrollToBottom();
      },
    });
  } catch (error) {
    if (error?.name !== "AbortError") {
      console.warn("[Assistant] Failed to resume turn stream", error);
    }
  } finally {
    if (messages.value[msgIdx]) messages.value[msgIdx].streaming = false;
    if (activeStreamController === controller) activeStreamController = null;
    if (
      shouldCleanActiveTurn({
        activeSessionId: activeSessionId.value,
        activeToken: activeTurnToken.value,
        currentEpoch: turnEpoch.value,
        requestSessionId: sessionId,
        requestToken,
      })
    ) {
      activeTurnId.value = null;
      activeTurnSessionId.value = null;
      activeTurnToken.value = null;
      isTyping.value = false;
    }
  }
};

const answerNowMessage = async () => {
  const sessionId = activeSessionId.value;
  const requestTurnId = activeTurnId.value;
  if (!sessionId || !requestTurnId) {
    return;
  }
  try {
    await requestAnswerNow(sessionId, requestTurnId);
    ElMessage.info(t("assistant.workspace.stream.answerNowAccepted"));
  } catch (error) {
    console.warn("[Assistant] answer-now failed", error);
  }
};

const continueTruncatedMessage = async (msg) => {
  const sessionId = activeSessionId.value;
  if (!sessionId || !msg?.turnRequestId || continuingTurnId.value) {
    return;
  }
  const account = accountLoadEpoch;
  continuingTurnId.value = msg.turnRequestId;
  try {
    const history = messages.value
      .slice(-6)
      .map((item) => ({ role: item.role, text: item.content }));
    const { data } = await continueAssistantTurn(
      sessionId,
      msg.turnRequestId,
      { newRequestId: createAssistantTurnId(), history },
    );
    if (disposed || account !== accountLoadEpoch || !isCurrentSession(sessionId)) return;
    const payload = data?.data || data || {};
    const contResp = payload.response || payload;
    const extraText = contResp?.answer || "";
    if (extraText) {
      msg.content = msg.content ? `${msg.content}\n\n${extraText}` : extraText;
    }
    msg.finishReason = contResp?.finishReason || "stop";
    msg.truncated = Boolean(contResp?.truncated) || contResp?.finishReason === "length";
    if (payload.requestId) msg.turnRequestId = payload.requestId;
    if (Array.isArray(contResp?.evidence) && contResp.evidence.length) {
      msg.evidence = [...(msg.evidence || []), ...contResp.evidence];
    }
    syncActiveSessionLocally({ messages: messages.value });
  } catch (error) {
    ElMessage.error(
      error?.response?.data?.msg || t("assistant.workspace.stream.continueFailed"),
    );
  } finally {
    continuingTurnId.value = null;
  }
};

const loadL1Traces = async () => {
  const account = accountLoadEpoch;
  l1TracesLoading.value = true;
  try {
    const { data } = await listAssistantMemoryL1Traces(
      selectedCourseId.value || undefined,
    );
    if (disposed || account !== accountLoadEpoch) return;
    l1Traces.value = Array.isArray(data?.data) ? data.data : [];
  } catch (error) {
    console.warn("[Assistant] Failed to load L1 traces", error);
    l1Traces.value = [];
  } finally {
    if (!disposed) l1TracesLoading.value = false;
  }
};

const synthesizeL3Memory = async () => {
  if (!selectedCourseId.value || synthesizeBusy.value) {
    return;
  }
  const isCurrent = captureMemoryView();
  synthesizeBusy.value = true;
  try {
    const { data } = await synthesizeCourseMemory(selectedCourseId.value);
    if (!isCurrent()) return;
    const created = data?.data || data;
    if (created && created.id != null) {
      applyMemory(created);
    }
    showMemorySuccess("synthesized");
  } catch (error) {
    if (!isCurrent()) return;
    ElMessage.error(
      error?.response?.data?.msg || t("assistant.workspace.memory.layers.synthesizeFailed"),
    );
  } finally {
    if (isCurrent()) synthesizeBusy.value = false;
  }
};

const jumpToMemoryEvidence = async (ev) => {
  if (!ev) return;
  const type = String(ev.type || ev.traceType || "").toUpperCase();
  if (type === "WRONG_QUESTION") {
    await router.push({
      path: "/wrong-questions",
      query: selectedCourseId.value ? { courseId: String(selectedCourseId.value) } : {},
    });
    return;
  }
  if (ev.sessionId != null && String(ev.sessionId) !== String(activeSessionId.value)) {
    await loadSession(String(ev.sessionId));
  }
};

  return {
    t,
    userInitial,
    messages,
    inputText,
    isTyping,
    inputRef,
    messagesContainer,
    sessions,
    sessionsUnavailable,
    activeSessionId,
    courses,
    selectedCourseId,
    showCourseDropdown,
    memories,
    memoryLoading,
    memoryError,
    memorySuccess,
    memoryScope,
    memoryStatus,
    memoryClearBusy,
    memoryItemBusy,
    memoryItemErrors,
    savedAssets,
    savedAssetLoading,
    savedAssetError,
    savedAssetSuccess,
    saveAssetBusy,
    draftMode,
    draftCount,
    pinnedRefs,
    turnRefs,
    attachReference,
    togglePinReference,
    removeReference,
    sessionViewMode,
    trashedSessions,
    trashedSessionsLoading,
    switchSessionViewMode,
    loadTrashedSessions,
    restoreTrashedSession,
    permanentlyDeleteTrashedSession,
    savedAssetViewMode,
    trashedSavedAssets,
    trashedSavedAssetsLoading,
    switchSavedAssetViewMode,
    softDeleteSavedAssetItem,
    restoreSavedAssetItem,
    permanentlyDeleteSavedAssetItem,
    l1Traces,
    l1TracesLoading,
    synthesizeBusy,
    continuingTurnId,
    loadL1Traces,
    synthesizeL3Memory,
    jumpToMemoryEvidence,
    answerNowMessage,
    continueTruncatedMessage,
    courseDropdownTriggerRef,
    courseDropdownMenuRef,
    composerShellRef,
    resetComposerViewport,
    trackComposerViewport,
    assistantMemories,
    assistantSavedAssets,
    currentCourseName,
    courseDetailTo,
    assistantCourseHint,
    workflowSummary,
    workflowStages,
    assistantEvidenceCount,
    assistantCurrentFocus,
    assistantCurrentFocusHint,
    assistantEvidenceHint,
    assistantNextAction,
    assistantNextActionHint,
    assistantInsightSummary,
    quickPrompts,
    formatTime,
    formatDate,
    formatMessage,
    assistantEvidence,
    openEvidence,
    loadSavedAssets,
    canSaveAssistantMessage,
    saveLatestAssistantAsset,
    loadMemories,
    handleMemoryFilterChange,
    confirmMemory,
    disableMemory,
    enableMemory,
    editMemory,
    deleteMemory,
    clearMemories,
    renameSession,
    deleteSession,
    toggleCourseDropdown,
    handleCourseTriggerKeydown,
    handleCourseMenuKeydown,
    handleCourseDropdownFocusout,
    selectCourse,
    preparingMessage,
    sendMessage,
    stopMessage,
    sendQuickPrompt,
    clearHistory,
    creatingSession,
    startNewSession,
    loadSession,
    coursesUnavailable,
    coursesLoading,
    retryCourses,
  };
}
