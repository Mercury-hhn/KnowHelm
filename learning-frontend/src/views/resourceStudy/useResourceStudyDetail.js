import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useRoute } from "vue-router";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "../../store/auth";
import http from "../../api/http";
import notify from "../../utils/notify";
import { ElButton, ElInput, ElSlider } from "element-plus";
import {
  loadProtectedAsset,
  downloadAuthenticatedAsset,
} from "../../utils/protectedAsset";
import { resolveSafeReturnTo } from "../../utils/safeReturnTo";
import { useStudySession } from "../../hooks/useStudySession";
import {
  ArrowLeft,
  BookOpenText,
  CheckCircle2,
  Circle,
  Clock3,
  FileText,
  Gauge,
  NotebookPen,
  PlayCircle,
  TimerReset,
} from "lucide-vue-next";
import {
  parsePreviewCandidateUrl,
  shouldAttachPreviewAuthorization,
  buildPreviewProbeHeaders,
  isPreviewContentTypeCompatible,
  isResolvablePreviewSourceUrl,
  buildPreviewCandidates,
  createPreviewRequestGate,
} from "./resourceStudyHelpers";

export function useResourceStudyDetail() {

const route = useRoute();
const auth = useAuthStore();
const { t } = useI18n();

const videoRef = ref(null);
const previewStatus = ref("loading");
const previewUrl = ref("");
const previewCandidates = ref([]);
const previewError = ref("");

const studyProgress = ref(null);
const sessionSeconds = ref(0);
const sessionRunning = ref(false);
const lastPausedAt = ref(null);
const noteText = ref("");
const noteSavedAt = ref(null);

const courseQuizzes = ref([]);
const quizError = ref(false);
const quizLoading = ref(false);

let sessionTimer = null;
let videoProgressSyncTimer = null;
let pendingVideoResumeTime = null;
let lastSyncedProgress = -1;
let lastVideoSyncSignature = "";
const previewRequestGate = createPreviewRequestGate();

const accountScope = computed(() =>
  auth.token
    ? `${auth.profile?.id ?? auth.profile?.userId ?? "anonymous"}:${auth.accountRevision ?? 0}`
    : "signed-out",
);
const accountStorageScope = computed(
  () => auth.profile?.id ?? auth.profile?.userId ?? "anonymous",
);
const manualProgress = ref(0);
const previewText = ref("");
const catalogMetadata = ref(null);
const catalogContextKey = computed(
  () =>
    `${accountScope.value}:${route.query.courseId || ""}:${route.query.resourceId || ""}`,
);
const actualResource = computed(() =>
  catalogMetadata.value?.key === catalogContextKey.value
    ? catalogMetadata.value.resource
    : null,
);
let activeAsset = null;
let activeMediaContext = null;
let resourceVersion = 0;
const completionPending = ref(false);
const manualSaving = ref(false);
const resourceCatalog = ref([]);
const safeExternalUrl = computed(() => {
  try {
    const url = new URL(sourceUrl.value);
    return ["http:", "https:"].includes(url.protocol) &&
      !url.username &&
      !url.password
      ? url.href
      : "";
  } catch {
    return "";
  }
});
const isExternal = computed(
  () =>
    Boolean(safeExternalUrl.value) &&
    new URL(safeExternalUrl.value).origin !== window.location.origin,
);
const isAudio = computed(() => resourceKind.value === "AUDIO");
const isText = computed(() => resourceKind.value === "TEXT");
const resourceSegments = computed(() => {
  const raw = route.params.pathMatch;
  if (Array.isArray(raw)) {
    return raw.filter(Boolean);
  }
  return String(raw || "")
    .split("/")
    .filter(Boolean);
});

const resourceRelativePath = computed(() => resourceSegments.value.join("/"));
const fileName = computed(() => resourceSegments.value.at(-1) || "resource");
const extension = computed(() => {
  const parts = fileName.value.split(".");
  return parts.length > 1 ? parts.at(-1).toLowerCase() : "";
});
const resourceKind = computed(() => {
  const explicit = String(
    actualResource.value?.type || actualResource.value?.resourceType || "",
  ).toUpperCase();
  if (["VIDEO", "AUDIO", "PDF", "LINK", "TEXT"].includes(explicit))
    return explicit;
  if (["mp4", "webm", "ogg", "mov"].includes(extension.value)) return "VIDEO";
  if (["mp3", "wav", "m4a", "aac", "oga"].includes(extension.value))
    return "AUDIO";
  if (["txt", "md", "csv", "json"].includes(extension.value)) return "TEXT";
  return extension.value === "pdf" ? "PDF" : "FILE";
});
const isVideo = computed(() => resourceKind.value === "VIDEO");
const isPdf = computed(() => resourceKind.value === "PDF");
const categoryLabel = computed(() => {
  const scope = resourceSegments.value[0] || "general";
  const map = {
    ai: t("resourceStudyPage.categories.ai"),
    python: t("resourceStudyPage.categories.python"),
    java: t("resourceStudyPage.categories.java"),
    web: t("resourceStudyPage.categories.web"),
    courseware: t("resourceStudyPage.categories.courseware"),
    demo: t("resourceStudyPage.categories.courseware"),
  };
  return (
    map[scope] ||
    t("resourceStudyPage.categories.default", { name: scope.toUpperCase() })
  );
});
const estimatedMinutes = ref(null);

const resourceTypeLabel = computed(() => {
  if (isExternal.value) return t("resourceStudyPage.evidence.externalType");
  if (isAudio.value) return t("resourceStudyPage.evidence.audioType");
  if (isText.value) return t("resourceStudyPage.evidence.textType");
  if (isVideo.value) return t("resourceStudyPage.types.video");
  if (isPdf.value) return t("resourceStudyPage.types.pdf");
  return t("resourceStudyPage.types.default");
});

const resourceTitle = computed(() => {
  if (actualResource.value?.name) return actualResource.value.name;
  const pure = fileName.value.replace(/\.[^/.]+$/, "");
  const pretty = pure
    .replace(/[-_]+/g, " ")
    .replace(/\bch(\d+)\b/i, (_, n) =>
      t("resourceStudyPage.fallbacks.chapter", { number: n }),
    )
    .trim();
  return pretty || t("resourceStudyPage.fallbacks.resourceTitle");
});

const resourceSubtitle = computed(() => {
  if (isVideo.value) {
    return t("resourceStudyPage.evidence.playbackHint");
  }
  if (isPdf.value) {
    return t("resourceStudyPage.subtitle.pdf");
  }
  return t("resourceStudyPage.subtitle.default");
});

const backTarget = computed(() => {
  const from = typeof route.query.from === "string" ? route.query.from : "";
  return resolveSafeReturnTo(from) || "/courses";
});

const parsePositiveId = (value) => {
  const parsed = Number(value);
  return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : null;
};

const inferCourseIdFromFromQuery = (rawFrom) => {
  if (typeof rawFrom !== "string") {
    return null;
  }
  let decoded;
  try {
    decoded = decodeURIComponent(rawFrom);
  } catch {
    return null;
  }
  const matched = decoded.match(/\/course\/(\d+)/i);
  return matched ? parsePositiveId(matched[1]) : null;
};

const sessionCourseId = computed(
  () =>
    parsePositiveId(route.query.courseId) ??
    inferCourseIdFromFromQuery(route.query.from),
);
const sessionSectionId = computed(() => parsePositiveId(route.query.sectionId));
const sessionResourceId = computed(() =>
  parsePositiveId(route.query.resourceId),
);
const sessionSyncEnabled = computed(() =>
  Boolean(
    sessionCourseId.value || sessionSectionId.value || sessionResourceId.value,
  ),
);

const sourceUrl = computed(() =>
  typeof route.query.sourceUrl === "string" ? route.query.sourceUrl.trim() : "",
);

const backendOrigin = computed(() => {
  const explicit =
    import.meta.env.VITE_RESOURCE_ORIGIN || import.meta.env.VITE_API_PROXY;
  if (explicit) {
    return explicit.replace(/\/+$/, "");
  }
  if (typeof window !== "undefined") {
    return `${window.location.protocol}//${window.location.hostname}:8080`;
  }
  return "http://localhost:8080";
});

const confirmedProgressLabel = computed(() =>
  studyProgress.value == null
    ? t("resourceStudyPage.evidence.unconfirmedProgress")
    : `${studyProgress.value}%`,
);
const studyProgressText = computed(() => {
  if (studyProgress.value == null)
    return t("resourceStudyPage.evidence.unconfirmedProgress");
  return t("resourceStudyPage.evidence.selfReportConfirmed");
});

const resourceHeaderIcon = computed(() =>
  isVideo.value ? PlayCircle : isPdf.value ? FileText : BookOpenText,
);

const previewStatusText = computed(() => {
  const map = {
    loading: t("resourceStudyPage.preview.status.loading"),
    ready: t("resourceStudyPage.preview.status.ready"),
    unavailable: t("resourceStudyPage.preview.status.unavailable"),
  };
  return (
    map[previewStatus.value] || t("resourceStudyPage.preview.status.unknown")
  );
});

const noteStatusText = computed(() =>
  noteSavedAt.value
    ? t("resourceStudyPage.notes.saved")
    : t("resourceStudyPage.notes.tip"),
);

const currentSessionLabel = computed(() =>
  formatDuration(sessionSeconds.value),
);
const totalStudyTimeLabel = computed(() =>
  formatDuration(backendDurationSeconds.value),
);
const sessionBadgeLabel = computed(() => {
  if (backendSessionStatus.value === "FINISH_FAILED") {
    return t("resourceStudyPage.session.status.finishUnconfirmed");
  }
  if (backendSessionStatus.value === "PAUSE_FAILED") {
    return t("resourceStudyPage.session.status.pauseUnconfirmed");
  }
  if (backendSessionPaused.value) {
    return t("resourceStudyPage.session.status.paused");
  }
  if (sessionRunning.value && sessionSyncEnabled.value) {
    return backendSessionId.value
      ? t("resourceStudyPage.session.status.backend")
      : t("resourceStudyPage.session.status.connecting");
  }
  if (sessionRunning.value) {
    return t("resourceStudyPage.session.status.local");
  }
  if (lastPausedAt.value) {
    return t("resourceStudyPage.session.status.paused");
  }
  return t("resourceStudyPage.session.status.idle");
});
const sessionBadgeClass = computed(() => {
  if (backendSessionPaused.value) {
    return "is-paused";
  }
  if (sessionRunning.value && sessionSyncEnabled.value) {
    return "is-running";
  }
  if (sessionRunning.value) {
    return "is-local";
  }
  if (lastPausedAt.value) {
    return "is-paused";
  }
  return "is-idle";
});
const sessionHint = computed(() => {
  if (backendSessionStatus.value === "FINISH_FAILED") {
    return t("resourceStudyPage.session.hints.finishUnconfirmed");
  }
  if (backendSessionStatus.value === "PAUSE_FAILED") {
    return t("resourceStudyPage.session.hints.pauseUnconfirmed");
  }
  if (backendSessionPaused.value && sessionRunning.value) {
    return t("resourceStudyPage.session.hints.blurred");
  }
  if (sessionRunning.value && sessionSyncEnabled.value) {
    if (backendSessionId.value) {
      return t("resourceStudyPage.session.hints.backend", {
        id: backendSessionId.value,
      });
    }
    return t("resourceStudyPage.session.hints.connecting");
  }
  if (sessionRunning.value) {
    return t("resourceStudyPage.session.hints.localOnly");
  }
  if (lastPausedAt.value) {
    return t("resourceStudyPage.session.hints.resume", {
      time: formatClockTime(lastPausedAt.value),
    });
  }
  if (!sessionSyncEnabled.value) {
    return t("resourceStudyPage.session.hints.missingContext");
  }
  return t("resourceStudyPage.session.hints.ready");
});

const {
  durationSeconds: backendDurationSeconds,
  sessionId: backendSessionId,
  paused: backendSessionPaused,
  status: backendSessionStatus,
} = useStudySession({
  accountScope,
  courseId: sessionCourseId,
  sectionId: sessionSectionId,
  resourceId: sessionResourceId,
  source: computed(() => `resource:${fileName.value}`),
  enabled: computed(() => sessionRunning.value && sessionSyncEnabled.value),
  pauseOnDisable: true,
  autoPauseOnBlur: true,
});

const checkpoints = computed(() => [
  {
    label: t("resourceStudyPage.evidence.selfReportCompletion"),
    done: studyProgress.value >= 100,
  },
]);

async function loadResourceCatalog() {
  const version = resourceVersion;
  resourceCatalog.value = [];
  if (!sessionCourseId.value) return;
  try {
    const { data } = await http.get(`/api/courses/${sessionCourseId.value}`);
    if (version !== resourceVersion) return;
    const payload = data?.data || {};
    const rows = (payload.sections || []).flatMap((section) =>
      (section.resources || []).map((resource) => ({
        ...resource,
        sectionId: resource.sectionId ?? section.id,
      })),
    );
    const metadata = rows.find(
      (resource) => String(resource.id) === String(sessionResourceId.value),
    );
    catalogMetadata.value = metadata
      ? { key: catalogContextKey.value, resource: metadata }
      : null;
    resourceCatalog.value = rows.flatMap((resource) => {
      if (!resource.id || !resource.url) return [];
      try {
        const url = new URL(resource.url, window.location.origin);
        if (
          url.origin !== window.location.origin ||
          !url.pathname.startsWith("/files/")
        )
          return [];
        const path = url.pathname.replace(/^\/files\/(?:resources\/)?/, "");
        const query = new URLSearchParams({
          courseId: String(sessionCourseId.value),
          resourceId: String(resource.id),
          from: backTarget.value,
          sourceUrl: url.pathname,
        });
        if (resource.sectionId)
          query.set("sectionId", String(resource.sectionId));
        return [
          {
            id: resource.id,
            name: resource.name || path,
            to: `/resources/${path}?${query}`,
          },
        ];
      } catch {
        return [];
      }
    });
  } catch {
    /* Optional catalog does not hide a resource or fabricate items. */
  }
}
async function loadCourseQuizzes() {
  const version = resourceVersion;
  courseQuizzes.value = [];
  quizError.value = false;
  if (
    !sessionCourseId.value ||
    (auth.profile?.role && auth.profile.role !== "STUDENT")
  )
    return;
  quizLoading.value = true;
  try {
    const { data } = await http.get(
      `/api/quizzes/course/${sessionCourseId.value}`,
    );
    if (version !== resourceVersion) return;
    courseQuizzes.value = (Array.isArray(data?.data) ? data.data : []).filter(
      (q) =>
        q.status === "PUBLISHED" &&
        Number.isSafeInteger(Number(q.id)) &&
        Number(q.id) > 0,
    );
  } catch {
    if (version === resourceVersion) quizError.value = true;
  } finally {
    if (version === resourceVersion) quizLoading.value = false;
  }
}
const storageKey = computed(
  () =>
    `learning:resource:${accountStorageScope.value}:${sessionCourseId.value || ""}:${resourceRelativePath.value}`,
);

function formatDuration(totalSeconds) {
  if (totalSeconds == null)
    return t("resourceStudyPage.evidence.unknownDuration");
  const safe = Math.max(0, Number(totalSeconds) || 0);
  const h = Math.floor(safe / 3600);
  const m = Math.floor((safe % 3600) / 60);
  const s = safe % 60;
  if (h > 0) return `${h}h ${String(m).padStart(2, "0")}m`;
  return `${m}m ${String(s).padStart(2, "0")}s`;
}

function formatClockTime(dateLike) {
  const date = dateLike instanceof Date ? dateLike : new Date(dateLike);
  if (Number.isNaN(date.getTime())) {
    return "--:--:--";
  }
  const hh = String(date.getHours()).padStart(2, "0");
  const mm = String(date.getMinutes()).padStart(2, "0");
  const ss = String(date.getSeconds()).padStart(2, "0");
  return `${hh}:${mm}:${ss}`;
}

async function syncCourseProgress(progressValue = studyProgress.value) {
  const courseId = sessionCourseId.value;
  const sectionId = sessionSectionId.value;
  const normalized = Math.max(
    0,
    Math.min(100, Math.round(Number(progressValue) || 0)),
  );
  if (!courseId || !sectionId || normalized === lastSyncedProgress) {
    return;
  }
  try {
    await http.put(
      "/api/progress",
      {
        courseId,
        sectionId,
        progress: normalized,
      },
      { timeout: 8000 },
    );
    lastSyncedProgress = normalized;
  } catch (error) {
    console.warn(
      "[ResourceStudyDetail] Failed to sync section progress",
      error,
    );
    throw error;
  }
}

async function loadVideoProgress(version = resourceVersion) {
  if (!isVideo.value || !sessionResourceId.value) {
    pendingVideoResumeTime = null;
    lastVideoSyncSignature = "";
    return;
  }
  try {
    const { data } = await http.get(
      `/api/learn/video/${sessionResourceId.value}/progress`,
      { timeout: 8000 },
    );
    if (version !== resourceVersion) return;
    const payload = data?.data || {};
    const currentTime = Number(payload.currentTime) || 0;
    const duration = Number(payload.duration) || 0;
    pendingVideoResumeTime = currentTime > 0 ? currentTime : null;
    applyPendingVideoProgress();
    if (duration > 0)
      estimatedMinutes.value = Math.max(1, Math.round(duration / 60));
  } catch (error) {
    console.warn("[ResourceStudyDetail] Failed to load video progress", error);
  }
}

function applyPendingVideoProgress() {
  const player = videoRef.value;
  if (!player || pendingVideoResumeTime === null) {
    return;
  }
  if (!Number.isFinite(player.duration) || player.duration <= 0) {
    return;
  }
  const maxTime = Math.max(player.duration - 1, 0);
  player.currentTime = Math.min(
    Math.max(Number(pendingVideoResumeTime) || 0, 0),
    maxTime,
  );
  pendingVideoResumeTime = null;
}

function scheduleVideoProgressSync(options = {}) {
  const player = videoRef.value;
  if (
    !activeMediaContext ||
    activeMediaContext.accountScope !== accountScope.value ||
    !player ||
    !Number.isFinite(player.duration) ||
    player.duration <= 0
  ) {
    return;
  }

  const { immediate = false, forceCompleted = false } = options;
  const currentTime = Math.max(0, Number(player.currentTime) || 0);
  const duration = Math.max(1, Number(player.duration) || 0);
  const completed = forceCompleted || Boolean(player.ended);
  const {
    resourceId,
    courseId,
    accountScope: mediaAccountScope,
  } = activeMediaContext;
  const version = resourceVersion;
  const signature = `${Math.floor(currentTime / 5) * 5}:${Math.round(duration)}:${completed ? 1 : 0}`;

  if (!immediate && signature === lastVideoSyncSignature) {
    return;
  }
  if (videoProgressSyncTimer) {
    window.clearTimeout(videoProgressSyncTimer);
  }

  const send = async () => {
    if (mediaAccountScope !== accountScope.value) return;
    try {
      await http.post(
        `/api/learn/video/${resourceId}/progress`,
        {
          currentTime,
          duration,
          completed,
          courseId: courseId || null,
        },
        { timeout: 8000 },
      );
      if (version === resourceVersion) lastVideoSyncSignature = signature;
    } catch (error) {
      console.warn(
        "[ResourceStudyDetail] Failed to sync video progress",
        error,
      );
    }
  };
  if (immediate) void send();
  else videoProgressSyncTimer = window.setTimeout(send, 1200);
}

function startLocalTimer() {
  if (sessionTimer) {
    return;
  }
  sessionTimer = window.setInterval(() => {
    sessionSeconds.value += 1;
    // Elapsed local time is not server-confirmed study duration.
  }, 1000);
}

function stopLocalTimer() {
  if (sessionTimer) {
    window.clearInterval(sessionTimer);
    sessionTimer = null;
  }
}

function startSession() {
  if (sessionRunning.value) return;
  sessionRunning.value = true;
  lastPausedAt.value = null;
  if (!(sessionSyncEnabled.value && backendSessionPaused.value)) {
    startLocalTimer();
  }
}

function pauseSession(options = {}) {
  const { silent = true } = options;
  const wasRunning = sessionRunning.value;
  sessionRunning.value = false;
  stopLocalTimer();

  scheduleVideoProgressSync({ immediate: true });
  if (wasRunning) {
    lastPausedAt.value = new Date();
    if (!silent) {
      notify.info(t("resourceStudyPage.messages.pauseSuccess"));
    }
  }
}

function toggleSession() {
  if (sessionRunning.value) {
    pauseSession({ silent: false });
  } else {
    startSession();
  }
}

function resetSession() {
  sessionSeconds.value = 0;
  pauseSession({ silent: true });
  lastPausedAt.value = null;
}

async function markCompleted() {
  if (
    completionPending.value ||
    !sessionCourseId.value ||
    !sessionSectionId.value
  )
    return;
  completionPending.value = true;
  const version = resourceVersion;
  try {
    await http.put("/api/progress", {
      courseId: sessionCourseId.value,
      sectionId: sessionSectionId.value,
      progress: 100,
    });
    if (version !== resourceVersion) return;
    await loadSectionProgress(version);
    if (version !== resourceVersion) return;
    if (studyProgress.value !== 100)
      throw new Error("Completion remains unconfirmed");
    manualProgress.value = 100;
    notify.success(t("resourceStudyPage.messages.markedCompleted"));
  } catch {
    if (version === resourceVersion) {
      await loadSectionProgress(version).catch(() => {});
      if (version === resourceVersion)
        notify.warning(t("resourceStudyPage.evidence.unconfirmed"));
    }
  } finally {
    if (version === resourceVersion) completionPending.value = false;
  }
}
async function loadSectionProgress(version = resourceVersion) {
  if (!sessionCourseId.value || !sessionSectionId.value) return;
  const sectionId = String(sessionSectionId.value);
  const { data } = await http.get(
    `/api/progress/course/${sessionCourseId.value}`,
    { headers: { "Cache-Control": "no-cache" } },
  );
  if (version !== resourceVersion) return;
  const progress = data?.data?.[sectionId];
  studyProgress.value =
    Number.isFinite(progress) && progress >= 0 && progress <= 100
      ? progress
      : null;
  if (studyProgress.value != null) manualProgress.value = studyProgress.value;
}
async function saveManualProgress() {
  if (manualSaving.value || completionPending.value) return;
  manualSaving.value = true;
  const version = resourceVersion;
  try {
    const value = manualProgress.value;
    await syncCourseProgress(value);
    if (version === resourceVersion) await loadSectionProgress(version);
    if (version === resourceVersion && studyProgress.value !== value)
      throw new Error("Progress unconfirmed");
  } catch {
    if (version === resourceVersion)
      notify.warning(t("resourceStudyPage.evidence.unconfirmed"));
  } finally {
    if (version === resourceVersion) manualSaving.value = false;
  }
}
function handleMediaEnded() {
  pauseSession();
}
async function downloadResource() {
  const candidate = previewCandidates.value.find((url) =>
    url.startsWith("/files/"),
  );
  if (!candidate) return;
  try {
    await downloadAuthenticatedAsset(candidate, fileName.value);
  } catch {
    notify.warning(t("resourceStudyPage.messages.previewUnavailable"));
  }
}

function handleVideoTimeUpdate() {
  const player = videoRef.value;
  if (!player || !Number.isFinite(player.duration) || player.duration <= 0) {
    return;
  }
  const ratio = Math.min(
    100,
    Math.round((player.currentTime / player.duration) * 100),
  );
  scheduleVideoProgressSync({ immediate: ratio >= 100 });
}

function handleVideoMetadata() {
  const player = videoRef.value;
  if (!player || !Number.isFinite(player.duration) || player.duration <= 0) {
    return;
  }
  estimatedMinutes.value = Math.max(1, Math.round(player.duration / 60));
  applyPendingVideoProgress();
}

function persistState() {
  if (!resourceRelativePath.value || typeof window === "undefined") return;
  const payload = {
    noteText: noteText.value,
    updatedAt: Date.now(),
  };
  window.localStorage.setItem(storageKey.value, JSON.stringify(payload));
  noteSavedAt.value = Date.now();
}

function revealNotes({ target }) {
  const box = target.getBoundingClientRect();
  // Native textarea focus may reveal only the first line below a long preview.
  if (box.top < 0 || box.bottom > window.innerHeight)
    target.scrollIntoView({ block: "center", inline: "nearest" });
}

function manualSaveNote() {
  persistState();
  notify.success(t("resourceStudyPage.messages.noteSaved"));
}

function restoreState() {
  if (!resourceRelativePath.value || typeof window === "undefined") return;
  studyProgress.value = null;
  sessionSeconds.value = 0;
  noteText.value = "";
  noteSavedAt.value = null;

  estimatedMinutes.value = null;
  manualProgress.value = 0;
  const raw = window.localStorage.getItem(storageKey.value);
  if (!raw) return;
  try {
    const parsed = JSON.parse(raw);
    // Persist only account-scoped local notes, never completion evidence.

    noteText.value = String(parsed.noteText || "");
  } catch (error) {
    console.warn("[ResourceStudyDetail] Failed to restore local state", error);
  }
}

function handlePreviewMediaError() {
  previewStatus.value = "unavailable";
  previewError.value = t("resourceStudyPage.messages.previewUnavailable");
  pauseSession();
  releasePreview();
}

function releasePreview() {
  const media = videoRef.value;
  if (media) {
    media.pause();
    media.removeAttribute("src");
    media.load();
  }
  activeMediaContext = null;
  activeAsset?.revoke();
  activeAsset = null;
  previewUrl.value = "";
  previewText.value = "";
}
async function resolvePreviewUrl() {
  const request = previewRequestGate.begin();
  releasePreview();
  previewStatus.value = "loading";
  previewError.value = "";
  if (isExternal.value) {
    previewUrl.value = safeExternalUrl.value;
    previewStatus.value = "ready";
    return;
  }
  const encodedPath = resourceRelativePath.value
    .split("/")
    .map(encodeURIComponent)
    .join("/");
  previewCandidates.value = [
    ...new Set(
      buildPreviewCandidates({
        sourceUrl: sourceUrl.value,
        encodedPath,
        backendOrigin: backendOrigin.value,
        browserOrigin: window.location.origin,
      }),
    ),
  ].filter((url) => {
    try {
      return (
        new URL(url, window.location.origin).origin === window.location.origin
      );
    } catch {
      return false;
    }
  });
  let primaryFailure;
  for (const candidate of previewCandidates.value) {
    let asset;
    try {
      asset = await loadProtectedAsset(candidate, { signal: request.signal });
      if (!previewRequestGate.isCurrent(request)) {
        asset.revoke();
        return;
      }
      if (isText.value) {
        const response = await fetch(asset.url, { signal: request.signal });
        const text = await response.text();
        if (!previewRequestGate.isCurrent(request)) {
          asset.revoke();
          return;
        }
        previewText.value = text;
      }
      activeAsset = asset;
      activeMediaContext =
        isVideo.value && sessionResourceId.value
          ? {
              resourceId: sessionResourceId.value,
              courseId: sessionCourseId.value,
              accountScope: accountScope.value,
            }
          : null;
      previewUrl.value = asset.url;
      previewStatus.value = "ready";
      return;
    } catch (error) {
      asset?.revoke();
      if (!previewRequestGate.isCurrent(request)) return;
      // Compatibility paths must not replace the requested resource's failure.
      primaryFailure ??= error;
      if ([401, 403].includes(primaryFailure?.response?.status)) break;
    }
  }
  if (!previewRequestGate.isCurrent(request)) return;
  previewStatus.value = "unavailable";
  previewError.value =
    primaryFailure?.response?.status === 403
      ? t("resourceStudyPage.evidence.forbidden")
      : t("resourceStudyPage.messages.previewUnavailable");
}

async function resetForResource() {
  scheduleVideoProgressSync({ immediate: true });
  resourceVersion++;
  sessionRunning.value = false;
  stopLocalTimer();
  if (videoProgressSyncTimer) clearTimeout(videoProgressSyncTimer);
  completionPending.value = false;
  manualSaving.value = false;
  lastSyncedProgress = -1;
  lastVideoSyncSignature = "";
  pendingVideoResumeTime = null;
  restoreState();
  const version = resourceVersion;
  void loadCourseQuizzes();
  void loadResourceCatalog();
  void loadVideoProgress(version);
  void loadSectionProgress(version).catch(() => {});
  await resolvePreviewUrl();
}

watch(
  () => [
    resourceRelativePath.value,
    sourceUrl.value,
    sessionResourceId.value,
    sessionCourseId.value,
    sessionSectionId.value,
    accountScope.value,
  ],
  () => {
    void resetForResource();
  },
  { immediate: true, flush: "sync" },
);

watch(
  () => backendSessionStatus.value,
  (status, previousStatus) => {
    if (!sessionRunning.value) {
      return;
    }
    if (["STARTING", "RESUMING", "FINISHING"].includes(status)) {
      stopLocalTimer();
      return;
    }
    if (
      [
        "TIMEOUT",
        "COMPLETED",
        "CANCELLED",
        "ERROR",
        "PAUSE_FAILED",
        "FINISH_FAILED",
      ].includes(status)
    ) {
      pauseSession({ silent: true });
      return;
    }
    if (status === "PAUSED") {
      stopLocalTimer();
      lastPausedAt.value = new Date();
      if (previousStatus !== "PAUSED") {
        notify.info(t("resourceStudyPage.messages.autoPaused"));
      }
      return;
    }
    if (status === "ACTIVE" && !sessionTimer) {
      startLocalTimer();
    }
  },
);

watch(
  [noteText],
  () => {
    persistState();
  },
  { deep: true },
);

const pauseForBackground = () => {
  if (document.visibilityState !== "hidden") return;
  videoRef.value?.pause();
  pauseSession();
};
onMounted(() =>
  document.addEventListener("visibilitychange", pauseForBackground),
);
onBeforeUnmount(() => {
  document.removeEventListener("visibilitychange", pauseForBackground);
  previewRequestGate.abort();
  pauseSession();
  releasePreview();
  persistState();
  // Flush captured video data before tearing down; queued writes retain IDs.
});

  return {
    videoRef,
    previewStatus,
    previewUrl,
    previewError,
    studyProgress,
    sessionRunning,
    noteText,
    courseQuizzes,
    quizError,
    quizLoading,
    manualProgress,
    previewText,
    completionPending,
    manualSaving,
    resourceCatalog,
    safeExternalUrl,
    isExternal,
    isAudio,
    isText,
    isVideo,
    isPdf,
    categoryLabel,
    estimatedMinutes,
    resourceTypeLabel,
    resourceTitle,
    resourceSubtitle,
    backTarget,
    sessionCourseId,
    sessionSectionId,
    sessionResourceId,
    confirmedProgressLabel,
    studyProgressText,
    resourceHeaderIcon,
    previewStatusText,
    noteStatusText,
    currentSessionLabel,
    totalStudyTimeLabel,
    sessionBadgeLabel,
    sessionBadgeClass,
    sessionHint,
    checkpoints,
    t,
    loadCourseQuizzes,
    startSession,
    pauseSession,
    toggleSession,
    resetSession,
    markCompleted,
    saveManualProgress,
    handleMediaEnded,
    downloadResource,
    handleVideoTimeUpdate,
    handleVideoMetadata,
    persistState,
    revealNotes,
    manualSaveNote,
    handlePreviewMediaError,
    resolvePreviewUrl,
  };
}
