import { computed, onBeforeUnmount, reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import {
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
  useRoute,
  useRouter,
} from "vue-router";
import { ElMessageBox } from "element-plus";
import http from "../../api/http";
import { useAuthStore } from "../../store/auth";
import notify from "../../utils/notify";
import dayjs from "dayjs";
import { buildEvidenceNavigationTarget } from "@/utils/evidenceNavigation";
import {
  buildPodcastDetailPayload,
  buildPodcastGeneratePayload,
  resolvePodcastAudioUrl as resolveStoredPodcastAudioUrl,
} from "../../utils/podcast";

export function usePodcastsPage() {
const resolvePodcastAudioUrl = (podcast) => {
  const value = resolveStoredPodcastAudioUrl(podcast);
  if (!value) return "";
  try {
    return new URL(value, window.location.origin).origin ===
      window.location.origin
      ? value
      : "";
  } catch {
    return "";
  }
};

const route = useRoute();

const router = useRouter();

const { t } = useI18n();

const auth = useAuthStore();

let contextEpoch = 0,
  listEpoch = 0,
  detailEpoch = 0,
  formRevision = 0;

let initializing = false,
  disposed = false;

const audioErrorId = ref(null);

const activeAudioId = ref(null),
  detailError = ref(false),
  detailTarget = ref(null),
  writeUncertain = ref(false);

const currentContext = (epoch) => !disposed && epoch === contextEpoch;

const loading = ref(true);

const podcasts = ref([]);

const detailVisible = ref(false);

const detailLoading = ref(false);

const podcastDetail = ref(null);

const detailFocus = ref("overview");

const deleting = ref(false);

const loadError = ref(false);

const generateVisible = ref(false);

const generating = ref(false);

const drafting = ref(false);

const draftLoaded = ref(false);

const courseOptions = ref([]);

const appliedPrefillSignature = ref("");

const focusedCourseId = ref(null);

const generateForm = reactive({
  courseId: null,
  sectionId: null,
  title: "",
  content: "",
});

const gradients = [
  "var(--gradient-card-1)",
  "var(--gradient-card-2)",
  "var(--gradient-card-6)",
  "var(--gradient-card-7)",
];

const normalizedStatus = (status) => {
  const raw = String(status || "")
    .trim()
    .toLowerCase();
  if (!raw) {
    return "unknown";
  }
  if (raw === "pending") {
    return "processing";
  }
  return raw;
};

const getPodcastRenderStatus = (podcastOrStatus) => {
  const status = normalizedStatus(
    typeof podcastOrStatus === "object"
      ? podcastOrStatus?.status
      : podcastOrStatus,
  );
  if (
    typeof podcastOrStatus === "object" &&
    status === "completed" &&
    !resolvePodcastAudioUrl(podcastOrStatus)
  ) {
    return "script_only";
  }
  return status;
};

const completedCount = computed(
  () =>
    podcasts.value.filter(
      (item) => getPodcastRenderStatus(item) === "completed",
    ).length,
);

const processingCount = computed(
  () =>
    podcasts.value.filter(
      (item) => getPodcastRenderStatus(item) === "processing",
    ).length,
);

const scriptOnlyCount = computed(
  () =>
    podcasts.value.filter(
      (item) => getPodcastRenderStatus(item) === "script_only",
    ).length,
);

const currentCourseId = computed(() => {
  const candidates = [
    focusedCourseId.value,
    generateForm.courseId,
    courseOptions.value[0]?.id,
  ];
  return (
    candidates.find(
      (value) => Number.isFinite(Number(value)) && Number(value) > 0,
    ) || null
  );
});

const currentCourseName = computed(() => {
  const targetId = Number(currentCourseId.value);
  if (!Number.isFinite(targetId) || targetId <= 0) {
    return t("common.unset");
  }
  return (
    courseOptions.value.find((item) => Number(item?.id) === targetId)?.title ||
    t("common.unset")
  );
});

const podcastEvidence = computed(() =>
  Array.isArray(podcastDetail.value?.evidence)
    ? podcastDetail.value.evidence
    : [],
);

const scopedCourseTitle = computed(() => {
  const targetId = Number(currentCourseId.value);
  if (!Number.isFinite(targetId) || targetId <= 0) {
    return "";
  }
  return (
    courseOptions.value.find((item) => Number(item?.id) === targetId)?.title ||
    ""
  );
});

const currentCourseDetailTo = computed(() =>
  Number.isFinite(Number(currentCourseId.value)) &&
  Number(currentCourseId.value) > 0
    ? `/course/${currentCourseId.value}`
    : "/courses",
);

const currentCoursePathTo = computed(() =>
  Number.isFinite(Number(currentCourseId.value)) &&
  Number(currentCourseId.value) > 0
    ? {
        path: "/learning-path",
        query: { courseId: String(currentCourseId.value) },
      }
    : "/learning-path",
);

const currentCourseHint = computed(() => {
  if (scopedCourseTitle.value) {
    return t("podcastsPage.focus.description");
  }
  if (loading.value || loadError.value) return "--";
  return `${t("podcastsPage.metrics.completed")} ${completedCount.value} · ${t("podcastsPage.metrics.processing")} ${processingCount.value}`;
});

const metricRailItems = computed(() => [
  {
    label: t("podcastsPage.metrics.completed"),
    value: loading.value || loadError.value ? "--" : completedCount.value,
    hint: t("podcastsPage.metrics.completedHint"),
    tone: "success",
  },
  {
    label: t("podcastsPage.metrics.processing"),
    value: loading.value || loadError.value ? "--" : processingCount.value,
    hint: t("podcastsPage.metrics.processingHint"),
    tone: "warning",
  },
  {
    label: t("podcastsPage.metrics.scriptOnly"),
    value: loading.value || loadError.value ? "--" : scriptOnlyCount.value,
    hint: t("podcastsPage.metrics.scriptOnlyHint"),
    tone: "accent",
  },
]);

const getGradient = (i) => gradients[i % gradients.length];

const formatDate = (d) =>
  d && dayjs(d).isValid() ? dayjs(d).format("YYYY/MM/DD") : "--";

const formatDurationLabel = (seconds) => {
  const total = Number(seconds);
  if (!Number.isFinite(total) || total <= 0) {
    return t("podcastsPage.duration.unknown");
  }
  const min = Math.floor(total / 60);
  const sec = total % 60;
  if (min <= 0) {
    return t("podcastsPage.duration.seconds", { seconds: sec });
  }
  return sec > 0
    ? t("podcastsPage.duration.minutesAndSeconds", {
        minutes: min,
        seconds: sec,
      })
    : t("podcastsPage.duration.minutes", { minutes: min });
};

const formatPodcastStatus = (podcastOrStatus) => {
  const statusKey = {
    completed: "completed",
    processing: "processing",
    failed: "failed",
    script_only: "scriptOnly",
  }[getPodcastRenderStatus(podcastOrStatus)];
  return statusKey
    ? t(`podcastsPage.status.${statusKey}`)
    : typeof podcastOrStatus === "object"
      ? podcastOrStatus?.status || t("podcastsPage.status.unknown")
      : podcastOrStatus || t("podcastsPage.status.unknown");
};

const getPodcastTagType = (podcast) => {
  const typeMap = {
    completed: "success",
    processing: "warning",
    failed: "danger",
    script_only: "info",
  };
  return typeMap[getPodcastRenderStatus(podcast)] || "info";
};

const getPodcastStateDescription = (podcast) => {
  const key = {
    completed: "ready",
    processing: "processing",
    failed: "failed",
    script_only: "scriptOnly",
  }[getPodcastRenderStatus(podcast)];
  return key ? t(`podcastsPage.card.${key}`) : t("podcastsPage.card.unknown");
};

const getPodcastSummary = (podcast) => {
  const preview = String(
    podcast?.scriptPreview || podcast?.script_preview || "",
  ).trim();
  if (preview) {
    return preview;
  }
  return getPodcastStateDescription(podcast);
};

const getQueryValue = (value) => {
  if (Array.isArray(value)) {
    return String(value[0] || "").trim();
  }
  return String(value || "").trim();
};

const applyRoutePrefill = () => {
  const queryCourseId = Number(getQueryValue(route.query.courseId));
  const queryTitle = getQueryValue(route.query.title);
  const queryContent = getQueryValue(route.query.content);
  const shouldAutoOpen = getQueryValue(route.query.autoOpen) === "1";
  const signature = JSON.stringify({
    courseId: Number.isFinite(queryCourseId) ? queryCourseId : null,
    title: queryTitle,
    content: queryContent,
  });

  if (signature === appliedPrefillSignature.value) {
    return;
  }
  appliedPrefillSignature.value = signature;

  if (Number.isFinite(queryCourseId) && queryCourseId > 0) {
    focusedCourseId.value = queryCourseId;
    generateForm.courseId = queryCourseId;
  } else {
    focusedCourseId.value = null;
  }

  if (queryTitle) {
    generateForm.title = queryTitle;
  }
  if (queryContent) {
    generateForm.content = queryContent;
    draftLoaded.value = true;
  }

  if (queryTitle || queryContent || currentCourseId.value) {
    notify.info(t("podcastsPage.messages.prefillLoaded"));
  }

  if (shouldAutoOpen) {
    generateVisible.value = true;
    const nextQuery = { ...route.query };
    delete nextQuery.autoOpen;
    router.replace({ path: route.path, query: nextQuery });
  }
};

const playPodcast = (podcast) => {
  if (!auth.isAuthenticated || !resolvePodcastAudioUrl(podcast)) {
    notify.warning(t("podcastsPage.messages.noAudio"));
    return;
  }
  audioErrorId.value = null;
  activeAudioId.value = podcast.id;
};

const audioLoadError = (id) => {
  if (activeAudioId.value !== id) return;
  activeAudioId.value = null;
  audioErrorId.value = id;
};

const openPodcastDetail = async (podcast, focus = "overview") => {
  if (!podcast?.id) return;
  const epoch = contextEpoch,
    request = ++detailEpoch;
  audioErrorId.value = null;
  detailTarget.value = { id: podcast.id };
  detailVisible.value = true;
  detailLoading.value = true;
  detailError.value = false;
  podcastDetail.value = null;
  activeAudioId.value = null;
  detailFocus.value = focus;
  try {
    const { data } = await http.get(`/api/podcast/${podcast.id}`);
    if (!currentContext(epoch) || request !== detailEpoch) return;
    if (
      !data?.data ||
      typeof data.data !== "object" ||
      Array.isArray(data.data)
    )
      throw new Error("Invalid detail");
    podcastDetail.value = buildPodcastDetailPayload(data.data, {
      id: podcast.id,
    });
  } catch {
    if (currentContext(epoch) && request === detailEpoch)
      detailError.value = true;
  } finally {
    if (currentContext(epoch) && request === detailEpoch)
      detailLoading.value = false;
  }
};

const openEvidence = (item) => {
  const courseId =
    item?.courseId || focusedCourseId.value || currentCourseId.value;
  const target = buildEvidenceNavigationTarget(item, courseId);
  if (target) {
    router.push(target);
    return;
  }
  notify.warning(t("podcastsPage.detail.evidenceEmptyDescription"));
};

const removePodcastCard = (podcast) => removePodcast(podcast);

const removePodcast = async (target = podcastDetail.value) => {
  const id = target?.id ?? podcastDetail.value?.id;
  if (!id || deleting.value) return;
  const epoch = contextEpoch;
  deleting.value = true;
  try {
    await ElMessageBox.confirm(
      t("podcastsPage.messages.deleteConfirm"),
      t("podcastsPage.actions.delete"),
      {
        type: "warning",
        confirmButtonText: t("common.delete"),
        cancelButtonText: t("common.cancel"),
      },
    );
    if (!currentContext(epoch)) return;
    try {
      await http.delete(`/api/podcast/${id}`);
      if (!currentContext(epoch)) return;
      notify.success(t("podcastsPage.messages.deleteSuccess"));
      if (podcastDetail.value?.id === id) {
        detailVisible.value = false;
        podcastDetail.value = null;
      }
      if (activeAudioId.value === id) activeAudioId.value = null;
      await loadPodcasts();
    } catch (error) {
      if (!currentContext(epoch)) return;
      const uncertain =
        !error?.response?.status || error.response.status >= 500;
      notify.error(
        t(
          uncertain
            ? "podcastsPage.messages.writeUncertain"
            : "podcastsPage.messages.deleteFailed",
        ),
      );
      // Reconcile via GET only; an ambiguous DELETE must never be repeated automatically.
      if (uncertain) await loadPodcasts();
    }
  } catch {
    /* Confirmation dismissed. */
  } finally {
    if (currentContext(epoch)) deleting.value = false;
  }
};

const loadCourseOptions = async (epoch) => {
  const requests = [
    http.get(
      auth.isTeacher || auth.isAdmin
        ? "/api/courses/teaching"
        : "/api/enrollments",
      { silentHttpError: true },
    ),
  ];
  const responses = await Promise.allSettled(requests);
  if (!currentContext(epoch)) return;
  const unique = new Map();
  for (const response of responses) {
    const items =
      response.status === "fulfilled" ? response.value.data?.data : null;
    if (Array.isArray(items))
      for (const item of items)
        if (item?.id != null) unique.set(String(item.id), item);
  }
  courseOptions.value = [...unique.values()];
  if (!generateForm.courseId && courseOptions.value.length)
    generateForm.courseId = courseOptions.value[0].id;
  applyRoutePrefill();
};

const validForm = () =>
  Number.isInteger(Number(generateForm.courseId)) &&
  Number(generateForm.courseId) > 0 &&
  generateForm.title.trim();

const generatePodcast = async () => {
  if (
    generating.value ||
    drafting.value ||
    writeUncertain.value ||
    !auth.isAuthenticated
  )
    return;
  if (!validForm()) {
    notify.warning(t("podcastsPage.messages.formRequired"));
    return;
  }
  const epoch = contextEpoch,
    revision = formRevision;
  const payload = buildPodcastGeneratePayload(generateForm);
  generating.value = true;
  try {
    const { data } = await http.post("/api/podcast/generate", payload);
    if (!currentContext(epoch)) return;
    const result = data?.data;
    const acceptedStatuses = [
      "completed",
      "processing",
      "pending",
      "failed",
      "script_only",
    ];
    if (
      typeof result?.id !== "number" ||
      !Number.isInteger(result.id) ||
      result.id <= 0 ||
      !acceptedStatuses.includes(result?.status)
    ) {
      throw new Error("Generation acceptance could not be confirmed");
    }
    notify.success(
      t("podcastsPage.messages.generateQueued", {
        status: formatPodcastStatus(data?.data?.status),
      }),
    );
    if (revision === formRevision) {
      clearDraft();
      generateVisible.value = false;
    }
    await loadPodcasts();
  } catch (error) {
    if (!currentContext(epoch)) return;
    writeUncertain.value =
      !error?.response?.status || error.response.status >= 500;
    notify.error(
      t(
        writeUncertain.value
          ? "podcastsPage.messages.writeUncertain"
          : "podcastsPage.messages.generateFailed",
      ),
    );
  } finally {
    if (currentContext(epoch)) generating.value = false;
  }
};

const generateDraft = async () => {
  if (
    drafting.value ||
    generating.value ||
    writeUncertain.value ||
    !auth.isAuthenticated
  )
    return;
  if (!validForm()) {
    notify.warning(t("podcastsPage.messages.draftRequired"));
    return;
  }
  const epoch = contextEpoch,
    revision = formRevision;
  const payload = buildPodcastGeneratePayload(generateForm);
  drafting.value = true;
  try {
    const { data } = await http.post("/api/podcast/draft", payload);
    if (
      !currentContext(epoch) ||
      revision !== formRevision ||
      !generateVisible.value
    )
      return;
    const script = String(data?.data?.script || "").trim();
    if (!script) {
      notify.warning(t("podcastsPage.messages.draftEmpty"));
      return;
    }
    generateForm.content = script;
    draftLoaded.value = true;
    notify.success(t("podcastsPage.messages.draftSuccess"));
  } catch {
    if (currentContext(epoch) && revision === formRevision)
      notify.error(t("podcastsPage.messages.draftFailed"));
  } finally {
    if (currentContext(epoch)) drafting.value = false;
  }
};

const loadPodcasts = async () => {
  const epoch = contextEpoch,
    request = ++listEpoch,
    courseId = currentCourseId.value;
  loading.value = true;
  loadError.value = false;
  podcasts.value = [];
  try {
    const { data } = await http.get("/api/podcast/list", {
      params: courseId ? { courseId } : undefined,
      silentHttpError: true,
    });
    if (!currentContext(epoch) || request !== listEpoch) return;
    if (!Array.isArray(data?.data)) throw new Error("Invalid podcast list");
    podcasts.value = data.data;
  } catch {
    if (currentContext(epoch) && request === listEpoch) loadError.value = true;
  } finally {
    if (currentContext(epoch) && request === listEpoch) loading.value = false;
  }
};

const dirty = computed(() =>
  Boolean(
    generateForm.title.trim() ||
      generateForm.content.trim() ||
      generateForm.sectionId,
  ),
);

const clearDraft = () => {
  generateForm.title = "";
  generateForm.content = "";
  generateForm.sectionId = null;
  draftLoaded.value = false;
  writeUncertain.value = false;
};

const allowDiscard = async () => {
  if (!dirty.value && !generating.value && !drafting.value) return true;
  try {
    await ElMessageBox.confirm(
      t("podcastsPage.messages.discardDraft"),
      t("common.confirm.title"),
      {
        type: "warning",
        confirmButtonText: t("common.confirm.confirm"),
        cancelButtonText: t("common.cancel"),
      },
    );
    return true;
  } catch {
    return false;
  }
};

const closeGenerate = async (done) => {
  if (generating.value || drafting.value) return;
  const epoch = contextEpoch;
  if (!(await allowDiscard()) || !currentContext(epoch)) return;
  clearDraft();
  generateVisible.value = false;
  if (typeof done === "function") done();
};

const beforeUnload = (event) => {
  if (dirty.value || generating.value || drafting.value) {
    event.preventDefault();
    event.returnValue = "";
  }
};

window.addEventListener("beforeunload", beforeUnload);

onBeforeRouteLeave(allowDiscard);

onBeforeRouteUpdate(async (to, from) => {
  const relevant = (query) =>
    JSON.stringify([query.courseId, query.title, query.content]);
  if (relevant(to.query) === relevant(from.query)) return true;
  if (!(await allowDiscard())) return false;
  clearDraft();
  return true;
});

watch(
  generateForm,
  () => {
    formRevision++;
  },
  { flush: "sync" },
);

watch(
  detailVisible,
  (visible) => {
    if (!visible) {
      detailEpoch++;
      detailLoading.value = false;
      activeAudioId.value = null;
    }
  },
  { flush: "sync" },
);

watch(() => route.query, applyRoutePrefill, { immediate: true, flush: "sync" });

watch(
  currentCourseId,
  () => {
    if (initializing) return;
    contextEpoch++;
    detailEpoch++;
    detailVisible.value = false;
    podcastDetail.value = null;
    activeAudioId.value = null;
    audioErrorId.value = null;
    generating.value = false;
    drafting.value = false;
    deleting.value = false;
    void loadPodcasts();
  },
  { flush: "sync" },
);

watch(
  () => [auth.profile?.id, auth.accountRevision, auth.isAuthenticated],
  () => {
    const epoch = ++contextEpoch;
    listEpoch++;
    detailEpoch++;
    initializing = true;
    podcasts.value = [];
    courseOptions.value = [];
    podcastDetail.value = null;
    detailVisible.value = false;
    generateVisible.value = false;
    activeAudioId.value = null;
    audioErrorId.value = null;
    generating.value = false;
    drafting.value = false;
    deleting.value = false;
    clearDraft();
    generateForm.courseId = null;
    appliedPrefillSignature.value = "";
    loadError.value = false;
    loading.value = Boolean(auth.isAuthenticated);
    if (!auth.isAuthenticated) {
      initializing = false;
      return;
    }
    void (async () => {
      await loadCourseOptions(epoch);
      if (!currentContext(epoch)) return;
      initializing = false;
      await loadPodcasts();
    })();
  },
  { immediate: true, flush: "sync" },
);

onBeforeUnmount(() => {
  disposed = true;
  contextEpoch++;
  window.removeEventListener("beforeunload", beforeUnload);
});

  return {
    resolvePodcastAudioUrl,
    t,
    audioErrorId,
    activeAudioId,
    detailError,
    detailTarget,
    writeUncertain,
    loading,
    podcasts,
    detailVisible,
    detailLoading,
    podcastDetail,
    detailFocus,
    deleting,
    loadError,
    generateVisible,
    generating,
    drafting,
    draftLoaded,
    courseOptions,
    generateForm,
    currentCourseName,
    podcastEvidence,
    scopedCourseTitle,
    currentCourseDetailTo,
    currentCoursePathTo,
    currentCourseHint,
    metricRailItems,
    getGradient,
    formatDate,
    formatDurationLabel,
    formatPodcastStatus,
    getPodcastTagType,
    getPodcastStateDescription,
    getPodcastSummary,
    playPodcast,
    audioLoadError,
    openPodcastDetail,
    openEvidence,
    removePodcastCard,
    removePodcast,
    generatePodcast,
    generateDraft,
    loadPodcasts,
    closeGenerate,
  };
}
