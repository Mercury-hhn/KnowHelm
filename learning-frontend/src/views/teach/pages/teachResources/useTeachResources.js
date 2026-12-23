import {
  computed,
  ref,
  reactive,
  onMounted,
  onBeforeUnmount,
  watch,
} from "vue";
import { useI18n } from "vue-i18n";
import { useRouter, useRoute, onBeforeRouteLeave } from "vue-router";
import { useAuthStore } from "@/store/auth";
import http from "../../../../api/http";
import notify from "../../../../utils/notify";
import {
  dismissTeachingWrite,
  listTeachingWrites,
  prepareTeachingWrite,
  sendTeachingWrite,
  teachingWriteErrorKey,
} from "@/utils/teachingWrites";
import dayjs from "dayjs";
import { ElMessageBox } from "element-plus";
import {
  Upload,
  MoreHorizontal,
  FolderOpen,
  Play,
  Headphones,
  ImageIcon,
  FileText,
} from "lucide-vue-next";

export function useTeachResources() {
const { t } = useI18n();

const router = useRouter();

const route = useRoute();

const auth = useAuthStore();

let epoch = 0,
  courseLoadRequest = 0,
  resourceRequest = 0,
  sectionRequest = 0,
  editRequest = 0,
  dialogVersion = 0;

let disposed = false;

let editBaseline = "",
  transcriptBaseline = "";

const current = (version) =>
  !disposed && version === epoch && auth.isAuthenticated;

const loading = ref(false),
  loadError = ref(""),
  coursesError = ref("");

const sectionsLoading = ref(false),
  sectionsError = ref("");

const editSectionsLoading = ref(false),
  editSectionsError = ref("");

const uploading = ref(false),
  uploadQueue = ref([]);

const uploadRecoveryError = ref("");

let uploadGeneration = 0,
  uploadEntryKey = 0;

let uploadAbort = null;

let selectedUploadFiles = new WeakSet();

const hasUploadDraft = computed(() =>
  uploadQueue.value.some((entry) => entry.file !== null),
);

const clearUploadQueue = () => {
  uploadGeneration++;
  uploadAbort?.abort();
  uploadAbort = null;
  uploadQueue.value.forEach((entry) => {
    entry.file = null;
  });
  uploadQueue.value = [];
  selectedUploadFiles = new WeakSet();
  uploading.value = false;
  if (fileInput.value) fileInput.value.value = "";
};

const pending = reactive(new Set());

const writeUncertain = ref(false);

let otherWriteUncertain = false;

const readbackReady = ref(false);

const hasDraft = computed(
  () =>
    (showEditDialog.value && JSON.stringify(resourceForm) !== editBaseline) ||
    (showTranscriptDialog.value &&
      JSON.stringify(transcriptForm) !== transcriptBaseline),
);

const unknownWrite = (error) =>
  error?.writeOutcomeUnknown ||
  !error?.response ||
  Number(error.response.status) >= 500 ||
  Number(error.response.data?.code) >= 500;

const canMutate = () =>
  auth.isAuthenticated &&
  !writeUncertain.value &&
  !coursesError.value &&
  !sectionsLoading.value &&
  !sectionsError.value &&
  !uploadRecoveryError.value;

const uncertainMessage = () => t("teach.resourcePreparation.unknownWrite");

const markFailure = (error, key, source = "other") => {
  if (unknownWrite(error)) {
    if (source !== "upload") otherWriteUncertain = true;
    writeUncertain.value = true;
    readbackReady.value = false;
  }
  notify.error(
    Number(error?.response?.data?.code || error?.response?.status) === 409
      ? t(teachingWriteErrorKey(error))
      : unknownWrite(error)
        ? uncertainMessage()
        : error?.response?.data?.msg || t(key),
  );
};

const inspectUnknown = async () => {
  const scope = epoch,
    generation = uploadGeneration;
  await loadResources();
  if (
    !current(scope) ||
    generation !== uploadGeneration ||
    !readbackReady.value
  )
    return;
  try {
    await ElMessageBox.confirm(t("teach.resourcePreparation.confirmReviewed"));
  } catch {
    return;
  }
  if (!current(scope) || generation !== uploadGeneration) return;
  writeUncertain.value = false;
  otherWriteUncertain = false;
};

const syncUploadRecords = (records) => {
  if (!auth.isAuthenticated || !selectedCourseId.value) return;
  for (const record of records) {
    if (
      record.actorId !== String(auth.profile?.id) ||
      String(record.payload.courseId) !== String(selectedCourseId.value)
    )
      continue;
    const file = record.fileMetadata;
    const fileKey = JSON.stringify([
      file.name,
      file.size,
      file.lastModified,
      file.type,
    ]);
    let entry = uploadQueue.value.find(
      (item) => item.requestKey === record.requestKey,
    );
    if (!entry)
      entry = uploadQueue.value.find(
        (item) => !item.requestKey && item.fileKey === fileKey,
      );
    if (!entry) {
      entry = reactive({
        key: ++uploadEntryKey,
        requestKey: record.requestKey,
        requestRecord: record,
        fileKey,
        name: file.name,
        file: null,
        courseId: record.payload.courseId,
        sectionId: record.payload.sectionId,
        status: "unknown",
        receiptState: null,
        resourceId: null,
        retryable: false,
      });
      uploadQueue.value.push(entry);
    }
    entry.requestKey = record.requestKey;
    entry.requestRecord = record;
    entry.receiptState = record.state;
    if (!entry.file && record.state === "COMPLETED") {
      entry.status = "saved";
      entry.resourceId = Number(record.resultId);
    } else if (!entry.file && record.state === "RESULT_DELETED") {
      entry.status = "unknown";
      entry.resourceId = Number(record.resultId);
      entry.retryable = false;
    }
  }
};

const recoverUploads = async () => {
  uploadRecoveryError.value = "";
  if (!selectedCourseId.value || !auth.isAuthenticated) return;
  try {
    syncUploadRecords(
      listTeachingWrites(auth.profile?.id, {
        operations: ["RESOURCE_UPLOAD"],
        courseId: selectedCourseId.value,
      }),
    );
  } catch (error) {
    uploadRecoveryError.value = t(teachingWriteErrorKey(error));
  }
};

const handleRecoveredUpload = async (receipt, record) => {
  if (
    !auth.isAuthenticated ||
    record.actorId !== String(auth.profile?.id) ||
    String(record.payload.courseId) !== String(selectedCourseId.value)
  )
    return;
  await recoverUploads();
  if (receipt.state === "COMPLETED") {
    if (
      !otherWriteUncertain &&
      !uploadQueue.value.some((item) => item.status === "unknown")
    )
      writeUncertain.value = false;
  }
  if (receipt.state !== "UNCONFIRMED") await loadResources();
};

const closeDialog = async (kind, done) => {
  if (saving.value || transcriptSubmitting.value) return;
  const scope = epoch,
    dialog = dialogVersion;
  if (hasDraft.value) {
    try {
      await ElMessageBox.confirm(t("teach.resourcePreparation.discardDraft"));
    } catch {
      return;
    }
  }
  if (!current(scope) || dialog !== dialogVersion) return;
  if (kind === "edit") showEditDialog.value = false;
  else showTranscriptDialog.value = false;
  if (typeof done === "function") done();
};

const resources = ref([]);

const courses = ref([]);

const sections = ref([]);

const editSections = ref([]);

const selectedCourseId = ref(null);

let managingCourseSelection = false;

const setCourseSelection = (value) => {
  managingCourseSelection = true;
  try {
    selectedCourseId.value = value;
  } finally {
    managingCourseSelection = false;
  }
};

const selectedSectionId = ref(null);

const fileInput = ref(null);

const subtitleFileInput = ref(null);

const showEditDialog = ref(false);

const editingResource = ref(null);

const saving = ref(false);

const showTranscriptDialog = ref(false);

const transcriptResource = ref(null);

const transcriptSubmitting = ref(false);

const subtitleUploadResource = ref(null);

const resourceForm = reactive({
  courseId: null,
  sectionId: null,
  type: "PDF",
  url: "",
  size: 0,
});

const transcriptForm = reactive({
  title: "",
  content: "",
});

const UNASSIGNED_SECTION_VALUE = "__unassigned__";

const DOCUMENT_TYPES = new Set([
  "pdf",
  "doc",
  "docx",
  "ppt",
  "pptx",
  "txt",
  "md",
]);

const VIDEO_TYPES = new Set(["video", "mp4", "webm", "mov", "avi"]);

const AUDIO_TYPES = new Set(["audio", "mp3", "wav", "ogg"]);

const IMAGE_TYPES = new Set(["image", "png", "jpg", "jpeg", "gif", "webp"]);

const SUBTITLE_TYPES = new Set(["srt", "vtt"]);

const INDEXABLE_TYPES = new Set([...DOCUMENT_TYPES, ...SUBTITLE_TYPES]);

const resourceTypeOptions = computed(() => [
  ...Array.from(DOCUMENT_TYPES).map((value) => ({
    value,
    label: value.toUpperCase(),
  })),
  ...Array.from(VIDEO_TYPES).map((value) => ({
    value,
    label: value.toUpperCase(),
  })),
  ...Array.from(AUDIO_TYPES).map((value) => ({
    value,
    label: value.toUpperCase(),
  })),
  ...Array.from(IMAGE_TYPES).map((value) => ({
    value,
    label: value.toUpperCase(),
  })),
  ...Array.from(SUBTITLE_TYPES).map((value) => ({
    value,
    label: value.toUpperCase(),
  })),
]);

const formatDate = (d) => (d ? dayjs(d).format("YYYY/MM/DD") : "");

const formatFileSize = (size) => {
  const value = Number(size);
  if (!Number.isFinite(value) || value <= 0) {
    return size === 0 ? "0 B" : "--";
  }
  if (value < 1024) return `${value} B`;
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`;
  if (value < 1024 * 1024 * 1024)
    return `${(value / (1024 * 1024)).toFixed(1)} MB`;
  return `${(value / (1024 * 1024 * 1024)).toFixed(1)} GB`;
};

const extractFileName = (url) => {
  const raw = String(url || "");
  if (!raw) return t("teach.resourceManager.states.untitledResource");
  const index = raw.lastIndexOf("/");
  return index >= 0 ? raw.slice(index + 1) : raw;
};

const resolveResourceUrl = (resource = {}) =>
  String(resource?.url || resource?.fileUrl || resource?.filePath || "").trim();

const resolveSameOriginFilesPath = (rawUrl) => {
  if (!rawUrl) return "";
  try {
    const parsed = new window.URL(rawUrl, window.location.origin);
    if (
      parsed.origin === window.location.origin &&
      parsed.pathname.startsWith("/files/")
    ) {
      return parsed.pathname.replace(/^\/files\//, "");
    }
  } catch (error) {
    console.warn("[TeachResources] resource URL normalization failed", error);
  }
  return "";
};

const normalizeResource = (item, sectionLookup = new Map()) => ({
  ...item,
  displayName: item?.fileName || item?.name || extractFileName(item?.url),
  typeLabel: item?.typeLabel || String(item?.type || "").toUpperCase(),
  sizeLabel: formatFileSize(item?.size),
  sectionTitle: item?.sectionId
    ? sectionLookup.get(Number(item.sectionId)) ||
      t("teach.resourceManager.states.sectionWithId", { id: item.sectionId })
    : t("teach.resourceManager.states.unboundSection"),
});

const getTypeIcon = (type) => {
  const normalized = String(type || "").toLowerCase();
  if (VIDEO_TYPES.has(normalized)) return Play;
  if (AUDIO_TYPES.has(normalized)) return Headphones;
  if (IMAGE_TYPES.has(normalized)) return ImageIcon;
  return FileText;
};

const getTypeClass = (type) => {
  const normalized = String(type || "").toLowerCase();
  if (VIDEO_TYPES.has(normalized)) return "type-video";
  if (AUDIO_TYPES.has(normalized)) return "type-audio";
  if (IMAGE_TYPES.has(normalized)) return "type-image";
  return "type-doc";
};

const triggerUpload = () => {
  if (!uploading.value && canMutate()) fileInput.value?.click();
};

const resourceExt = (resource) => {
  const raw = String(resource?.url || "");
  const clean = raw.split("?")[0];
  const idx = clean.lastIndexOf(".");
  const ext = idx >= 0 ? clean.slice(idx + 1).toLowerCase() : "";
  return ext || String(resource?.type || "").toLowerCase();
};

const resourceSupportsIndex = (resource) =>
  INDEXABLE_TYPES.has(resourceExt(resource));

const resourceSupportsTranscript = (resource) =>
  VIDEO_TYPES.has(resourceExt(resource)) ||
  AUDIO_TYPES.has(resourceExt(resource));

const knowledgeTagType = (status) =>
  ({ READY: "success", FAILED: "danger", EMPTY: "warning", PARSING: "info" })[
    status
  ] || "info";

const knowledgeLabel = (status, chunkCount) => {
  if (status === "READY" && Number(chunkCount) > 0) {
    return t("teach.resourceManager.knowledge.readyWithChunks", {
      count: chunkCount,
    });
  }
  return [
    "READY",
    "FAILED",
    "EMPTY",
    "PARSING",
    "DISABLED",
    "SKIPPED",
  ].includes(status)
    ? t(`teach.resourceManager.knowledge.status.${status.toLowerCase()}`)
    : "--";
};

const filteredResources = computed(() => {
  if (!selectedSectionId.value) {
    return resources.value;
  }
  if (selectedSectionId.value === UNASSIGNED_SECTION_VALUE) {
    return resources.value.filter((item) => !item.sectionId);
  }
  return resources.value.filter(
    (item) => Number(item.sectionId) === Number(selectedSectionId.value),
  );
});

const resourceMetrics = computed(() => [
  {
    label: t("teach.resourceManager.metrics.total"),
    value:
      loading.value || loadError.value || coursesError.value
        ? "--"
        : resources.value.length,
  },
  {
    label: t("teach.resourceManager.metrics.indexed"),
    value:
      loading.value || loadError.value || coursesError.value
        ? "--"
        : resources.value.filter((item) => item.knowledgeStatus === "READY")
            .length,
  },
  {
    label: t("teach.resourceManager.metrics.media"),
    value:
      loading.value || loadError.value || coursesError.value
        ? "--"
        : resources.value.filter((item) => resourceSupportsTranscript(item))
            .length,
  },
]);

const resolveResourceType = (file) => {
  const rawName = String(file?.name || "");
  const idx = rawName.lastIndexOf(".");
  return idx >= 0 ? rawName.slice(idx + 1).toLowerCase() : "file";
};

const normalizeIndexingStatus = (status) =>
  String(status || "")
    .trim()
    .toUpperCase();

const getUploadIndexingStatus = (response) =>
  normalizeIndexingStatus(response?.data?.data?.indexingStatus);

const notifyUploadOutcome = (uploadResponses) => {
  const statuses = uploadResponses.map(getUploadIndexingStatus);
  const failedCount = statuses.filter((status) => status === "FAILED").length;
  if (failedCount > 0) {
    notify.warning(
      t("teach.resourceManager.messages.uploadedIndexingFailed", {
        count: failedCount,
      }),
      { duration: 4200, showClose: true },
    );
    return;
  }

  if (statuses.some((status) => status === "DISABLED")) {
    notify.success(
      t("teach.resourceManager.messages.uploadedIndexingDisabled"),
    );
    return;
  }

  if (statuses.some((status) => status === "SKIPPED")) {
    notify.success(t("teach.resourceManager.messages.uploadedIndexingSkipped"));
    return;
  }

  notify.success(t("teach.resourceManager.messages.uploaded"));
};

const loadSections = async (courseId = selectedCourseId.value) => {
  const scope = epoch;
  const request = ++sectionRequest;
  const resolvedCourseId = Number(courseId);
  sectionsError.value = "";
  sectionsLoading.value = false;
  if (!Number.isFinite(resolvedCourseId) || resolvedCourseId <= 0) {
    sections.value = [];
    return;
  }
  sectionsLoading.value = true;
  try {
    const { data } = await http.get(
      `/api/courses/${resolvedCourseId}/sections`,
      { silentHttpError: true },
    );
    if (!current(scope) || request !== sectionRequest) return;
    if (!Array.isArray(data?.data)) throw new Error("Invalid sections");
    sections.value = data.data;
  } catch (e) {
    if (!current(scope) || request !== sectionRequest) return;
    sections.value = [];
    sectionsError.value = t(
      e?.response?.status === 403
        ? "teach.resourcePreparation.forbidden"
        : "teach.resourceManager.messages.sectionLoadFailed",
    );
    console.warn("[TeachResources] sections load failed", e);
  } finally {
    if (current(scope) && request === sectionRequest)
      sectionsLoading.value = false;
  }
};

const loadEditSections = async (courseId) => {
  const scope = epoch,
    request = ++editRequest;
  const resolvedCourseId = Number(courseId);
  editSectionsError.value = "";
  editSectionsLoading.value = false;
  editSections.value = [];
  if (!Number.isFinite(resolvedCourseId) || resolvedCourseId <= 0) {
    editSections.value = [];
    return;
  }
  editSectionsLoading.value = true;
  try {
    const { data } = await http.get(
      `/api/courses/${resolvedCourseId}/sections`,
      { silentHttpError: true },
    );
    if (!current(scope) || request !== editRequest) return;
    if (!Array.isArray(data?.data))
      throw new Error("Invalid editable sections");
    editSections.value = data.data;
  } catch (e) {
    if (!current(scope) || request !== editRequest) return;
    editSections.value = [];
    editSectionsError.value = t(
      e?.response?.status === 403
        ? "teach.resourcePreparation.forbidden"
        : "teach.resourceManager.messages.editSectionLoadFailed",
    );
    console.warn("[TeachResources] edit sections load failed", e);
  } finally {
    if (current(scope) && request === editRequest)
      editSectionsLoading.value = false;
  }
};

const handleUpload = async (event) => {
  const files = Array.from(event.target.files || []);
  event.target.value = "";
  if (!files.length || uploading.value || !canMutate()) return;
  const targetCourse = selectedCourseId.value,
    targetSection = selectedSectionId.value;
  if (!targetCourse) {
    notify.warning(t("teach.resourceManager.messages.courseRequired"));
    return;
  }
  const scope = epoch,
    generation = uploadGeneration;
  const currentSelection = () =>
    current(scope) && generation === uploadGeneration;
  const entries = [];
  uploading.value = true;
  try {
    for (const file of files) {
      let explicitNew = false;
      // Object identity only suppresses the same selection event. Metadata
      // cannot establish content identity for a newly selected File.
      if (selectedUploadFiles.has(file)) continue;
      const fileKey = JSON.stringify([
        file.name,
        file.size,
        file.lastModified,
        file.type,
      ]);
      const collisions = uploadQueue.value.filter(
        (entry) => entry.fileKey === fileKey,
      );
      if (collisions.some((entry) => entry.status === "unknown")) {
        notify.warning(t("teach.resourcePreparation.duplicateUnknown"));
        continue;
      }
      if (collisions.length) {
        try {
          await ElMessageBox.confirm(
            t("teach.resourcePreparation.duplicateSelection", {
              name: file.name,
            }),
            { confirmButtonText: t("teach.resourcePreparation.uploadAsNew") },
          );
        } catch {
          if (!currentSelection()) return;
          continue;
        }
        if (!currentSelection() || !canMutate()) return;
        explicitNew = true;
      }
      selectedUploadFiles.add(file);
      const entry = reactive({
        key: ++uploadEntryKey,
        fileKey,
        name: file.name,
        file,
        courseId: targetCourse,
        sectionId: targetSection,
        status: "pending",
        resourceId: null,
        retryable: false,
        requestKey: null,
        requestRecord: null,
        explicitNew,
      });
      entries.push(entry);
      uploadQueue.value.push(entry);
    }
  } finally {
    if (currentSelection()) uploading.value = false;
  }
  if (currentSelection()) await uploadEntries(entries);
};

const retryUpload = async (entry) => {
  if (entry?.status !== "failed" || !entry.retryable) return;
  await uploadEntries([entry]);
};

const resumeUpload = async (entry) => {
  if (entry?.status !== "pending") return;
  await uploadEntries([entry]);
};

const uploadEntries = async (entries) => {
  if (!entries.length || uploading.value || !canMutate()) return;
  const scope = epoch,
    generation = uploadGeneration;
  const controller = new window.AbortController();
  uploadAbort = controller;
  const currentUpload = () => current(scope) && generation === uploadGeneration;
  uploading.value = true;
  const responses = [];
  try {
    for (const entry of entries) {
      if (!currentUpload() || writeUncertain.value) break;
      if (
        !uploadQueue.value.includes(entry) ||
        !entry.file ||
        entry.courseId !== selectedCourseId.value ||
        (entry.status !== "pending" &&
          !(entry.status === "failed" && entry.retryable))
      )
        continue;
      const file = entry.file;
      const allowed = new Set([
        ...DOCUMENT_TYPES,
        ...VIDEO_TYPES,
        ...AUDIO_TYPES,
        ...IMAGE_TYPES,
        ...SUBTITLE_TYPES,
      ]);
      if (
        !allowed.has(resolveResourceType(file)) ||
        file.size > 200 * 1024 * 1024
      ) {
        entry.status = "failed";
        entry.retryable = false;
        entry.file = null;
        notify.warning(
          t(
            file.size > 200 * 1024 * 1024
              ? "teach.resourcePreparation.fileTooLarge"
              : "teach.resourcePreparation.unsupportedType",
          ),
        );
        continue;
      }
      entry.status = "uploading";
      entry.retryable = false;
      let record;
      try {
        if (entry.explicitNew && !entry.requestRecord) {
          // Choosing a new resource explicitly acknowledges matching saved local
          // intents; their server resource and result ID remain intact.
          const confirmed = listTeachingWrites(auth.profile?.id, {
            operations: ["RESOURCE_UPLOAD"],
            courseId: entry.courseId,
          }).filter((item) => {
            const meta = item.fileMetadata;
            return (
              item.state === "COMPLETED" &&
              JSON.stringify([
                meta.name,
                meta.size,
                meta.lastModified,
                meta.type,
              ]) === entry.fileKey
            );
          });
          for (const previous of confirmed) dismissTeachingWrite(previous);
        }
        record =
          entry.requestRecord ||
          prepareTeachingWrite({
            actorId: auth.profile?.id,
            operation: "RESOURCE_UPLOAD",
            payload: {
              courseId: entry.courseId,
              sectionId:
                entry.sectionId && entry.sectionId !== UNASSIGNED_SECTION_VALUE
                  ? entry.sectionId
                  : null,
              type: resolveResourceType(file),
            },
            file,
          });
        entry.requestKey = record.requestKey;
        entry.requestRecord = record;
      } catch (error) {
        if (!currentUpload()) return;
        entry.status = "failed";
        entry.retryable = true;
        uploadRecoveryError.value = t(teachingWriteErrorKey(error));
        notify.error(uploadRecoveryError.value);
        break;
      }
      try {
        const result = await sendTeachingWrite(record, {
          file,
          signal: controller.signal,
        });
        if (!currentUpload()) return;
        const rawId = result?.id;
        const resourceId = ["number", "string"].includes(typeof rawId)
          ? Number(rawId)
          : NaN;
        if (!Number.isSafeInteger(resourceId) || resourceId <= 0)
          throw new Error("Unconfirmed upload");
        entry.status = "saved";
        entry.resourceId = resourceId;
        entry.file = null;
        responses.push({ data: { data: result } });
      } catch (error) {
        if (!currentUpload()) return;
        if (error.confirmedResult?.id) {
          entry.status = "saved";
          entry.resourceId = Number(error.confirmedResult.id);
          entry.file = null;
          uploadRecoveryError.value = t(teachingWriteErrorKey(error));
          notify.error(uploadRecoveryError.value);
          responses.push({ data: { data: error.confirmedResult } });
          continue;
        }
        const uncertain = unknownWrite(error);
        entry.status = uncertain ? "unknown" : "failed";
        entry.retryable = !uncertain;
        if (uncertain) entry.file = null;
        markFailure(
          error,
          "teach.resourceManager.messages.uploadFailed",
          "upload",
        );
      }
    }
    if (!currentUpload()) return;
    if (responses.length) notifyUploadOutcome(responses);
    await loadResources();
  } finally {
    if (currentUpload()) {
      uploading.value = false;
      uploadAbort = null;
    }
  }
};

const triggerSubtitleFileImport = (resource) => {
  subtitleUploadResource.value = resource;
  subtitleFileInput.value?.click();
};

const handleSubtitleFileImport = async (event) => {
  const scope = epoch;
  const file = event.target.files?.[0];
  const resource = subtitleUploadResource.value;
  if (!file || !resource?.id) {
    event.target.value = "";
    return;
  }
  if (!canMutate() || pending.has(resource.id)) return;
  pending.add(resource.id);
  try {
    const formData = new FormData();
    formData.append("file", file);
    formData.append(
      "title",
      `${resource.displayName} ${t("teach.resourceManager.states.transcriptSuffix")}`,
    );
    await http.post(
      `/api/resources/${resource.id}/knowledge/transcript-file`,
      formData,
    );
    if (!current(scope)) return;
    notify.success(t("teach.resourceManager.messages.subtitleFileSaved"));
    await loadResources();
  } catch (e) {
    if (current(scope))
      markFailure(e, "teach.resourceManager.messages.subtitleFileFailed");
  } finally {
    if (current(scope)) pending.delete(resource.id);
    if (current(scope)) subtitleUploadResource.value = null;
    event.target.value = "";
  }
};

const reindexKnowledge = async (resource) => {
  if (!canMutate() || pending.has(resource.id)) return;
  const scope = epoch;
  pending.add(resource.id);
  try {
    await http.post(`/api/resources/${resource.id}/knowledge/reindex`);
    if (!current(scope)) return;
    await loadResources(); // Status comes from the server, never a local READY flag.
  } catch (error) {
    if (current(scope))
      markFailure(error, "teach.resourceManager.messages.reindexFailed");
  } finally {
    if (current(scope)) pending.delete(resource.id);
  }
};

const openTranscriptDialog = (resource) => {
  if (!canMutate() || hasDraft.value) return;
  dialogVersion++;
  transcriptResource.value = resource;
  transcriptForm.title = `${resource.displayName} ${t("teach.resourceManager.states.transcriptSuffix")}`;
  transcriptForm.content = "";
  transcriptBaseline = JSON.stringify(transcriptForm);
  showTranscriptDialog.value = true;
};

const submitTranscript = async () => {
  if (transcriptSubmitting.value || !canMutate()) return;
  const scope = epoch,
    target = transcriptResource.value?.id;
  if (!target) {
    return;
  }
  if (!transcriptForm.content.trim()) {
    notify.warning(t("teach.resourceManager.messages.transcriptRequired"));
    return;
  }
  transcriptSubmitting.value = true;
  try {
    await http.post(`/api/resources/${target}/knowledge/transcript`, {
      title: transcriptForm.title,
      content: transcriptForm.content,
    });
    if (!current(scope)) return;
    notify.success(t("teach.resourceManager.messages.transcriptSaved"));
    showTranscriptDialog.value = false;
    await loadResources();
  } catch (e) {
    if (current(scope))
      markFailure(e, "teach.resourceManager.messages.transcriptFailed");
  } finally {
    if (current(scope)) transcriptSubmitting.value = false;
  }
};

const downloadResource = (r) => {
  const filesPath = resolveSameOriginFilesPath(resolveResourceUrl(r));
  if (filesPath) {
    router.push(
      `/resources/${filesPath.split("/").map(encodeURIComponent).join("/")}`,
    );
    return;
  }
  notify.warning(
    t("teach.resourceManager.messages.externalResourceUnavailable"),
  );
};

const deleteResource = async (id) => {
  if (!canMutate() || pending.has(id)) return;
  const scope = epoch;
  try {
    await ElMessageBox.confirm(
      t("teach.resourceManager.messages.deleteConfirm"),
      t("teach.resourceManager.actions.delete"),
      {
        confirmButtonText: t("teach.resourceManager.actions.delete"),
        cancelButtonText: t("teach.resourceManager.actions.cancel"),
        type: "warning",
        confirmButtonClass: "el-button--danger",
      },
    );
  } catch {
    return;
  }
  if (!current(scope) || !canMutate() || pending.has(id)) return;
  pending.add(id);
  try {
    await http.delete(`/api/resources/${id}`);
    if (!current(scope)) return;
    notify.success(t("teach.resourceManager.messages.deleted"));
    await loadResources();
  } catch (e) {
    if (current(scope))
      markFailure(e, "teach.resourceManager.messages.deleteFailed");
  } finally {
    if (current(scope)) pending.delete(id);
  }
};

const loadResources = async () => {
  const scope = epoch,
    request = ++resourceRequest;
  loading.value = true;
  loadError.value = "";
  readbackReady.value = false;
  try {
    const params = selectedCourseId.value
      ? { courseId: selectedCourseId.value }
      : undefined;
    const { data } = await http.get("/api/resources", {
      params,
      silentHttpError: true,
    });
    if (!current(scope) || request !== resourceRequest) return;
    if (!Array.isArray(data?.data)) throw new Error("Invalid resources");
    const sectionLookup = new Map();
    sections.value.forEach((item) =>
      sectionLookup.set(
        Number(item.id),
        item.title || t("teach.resourceManager.states.untitledSection"),
      ),
    );
    resources.value = Array.isArray(data?.data)
      ? data.data.map((item) => normalizeResource(item, sectionLookup))
      : [];
    readbackReady.value = true;
  } catch (e) {
    if (!current(scope) || request !== resourceRequest) return;
    loadError.value = t(
      e?.response?.status === 403
        ? "teach.resourcePreparation.forbidden"
        : "teach.resourcePreparation.loadFailed",
    );
    resources.value = [];
    console.warn("[TeachResources] resources load failed", e);
  } finally {
    if (current(scope) && request === resourceRequest) loading.value = false;
  }
};

const loadCourses = async () => {
  const scope = epoch;
  coursesError.value = "";
  try {
    const { data } = await http.get("/api/courses/teaching", {
      silentHttpError: true,
    });
    if (!current(scope)) return;
    if (!Array.isArray(data.data)) throw new Error("Invalid courses");
    courses.value = data.data;
    if (
      route.query.courseId &&
      courses.value.some((c) => String(c.id) === String(route.query.courseId))
    )
      setCourseSelection(Number(route.query.courseId));
    if (!selectedCourseId.value && courses.value.length) {
      setCourseSelection(courses.value[0].id);
    }
  } catch (e) {
    if (!current(scope)) return;
    courses.value = [];
    coursesError.value = t(
      e?.response?.status === 403
        ? "teach.resourcePreparation.forbidden"
        : "teach.resourcePreparation.loadFailed",
    );
    console.warn("[TeachResources] courses load failed", e);
  }
};

const openEditDialog = async (resource) => {
  if (!canMutate() || hasDraft.value) return;
  const scope = epoch,
    dialog = ++dialogVersion;
  editingResource.value = resource;
  Object.assign(resourceForm, {
    courseId: resource.courseId || null,
    sectionId: resource.sectionId || null,
    type: resource.type || "pdf",
    url: resource.url || "",
    size: Number(resource.size) || 0,
  });
  await loadEditSections(resource.courseId);
  if (!current(scope) || dialog !== dialogVersion) return;
  editBaseline = JSON.stringify(resourceForm);
  showEditDialog.value = true;
};

const handleEditCourseChange = async (courseId) => {
  resourceForm.sectionId = null;
  await loadEditSections(courseId);
};

const saveResource = async () => {
  if (
    saving.value ||
    !canMutate() ||
    editSectionsLoading.value ||
    editSectionsError.value
  )
    return;
  const scope = epoch;
  if (!editingResource.value?.id) {
    return;
  }
  if (!resourceForm.courseId) {
    notify.warning(t("teach.resourceManager.messages.courseRequired"));
    return;
  }
  saving.value = true;
  try {
    await http.put(`/api/resources/${editingResource.value.id}`, {
      courseId: resourceForm.courseId,
      sectionId: resourceForm.sectionId || null,
      type: resourceForm.type,
      url: resourceForm.url,
      size: Number(resourceForm.size) || 0,
    });
    if (!current(scope)) return;
    notify.success(t("teach.resourceManager.messages.updated"));
    showEditDialog.value = false;
    await loadCourseResources(selectedCourseId.value || resourceForm.courseId);
  } catch (e) {
    if (current(scope))
      markFailure(e, "teach.resourceManager.messages.updateFailed");
  } finally {
    if (current(scope)) saving.value = false;
  }
};

const loadCourseResources = async (target = selectedCourseId.value) => {
  const scope = epoch,
    request = ++courseLoadRequest;
  resourceRequest++;
  loading.value = true;
  loadError.value = "";
  readbackReady.value = false;
  await loadSections(target);
  if (current(scope) && request === courseLoadRequest) {
    await loadResources();
    if (current(scope) && request === courseLoadRequest) await recoverUploads();
  }
};

const retryWorkspace = async () => {
  const scope = epoch;
  if (coursesError.value) await loadCourses();
  if (current(scope) && !coursesError.value) {
    await loadCourseResources();
  }
};

watch(
  selectedCourseId,
  async (value) => {
    clearUploadQueue();
    uploadRecoveryError.value = "";
    writeUncertain.value = false;
    otherWriteUncertain = false;
    // Invalidate both reads before awaiting the next course's sections.
    courseLoadRequest++;
    resourceRequest++;
    sectionRequest++;
    selectedSectionId.value = null;
    resources.value = [];
    sections.value = [];
    sectionsError.value = "";
    sectionsLoading.value = false;
    readbackReady.value = false;
    if (!managingCourseSelection) await loadCourseResources(value);
  },
  { flush: "sync" },
);

const protectDraft = (event) => {
  if (
    hasDraft.value ||
    hasUploadDraft.value ||
    uploading.value ||
    writeUncertain.value
  ) {
    event.preventDefault();
    event.returnValue = "";
  }
};

onBeforeRouteLeave(async () => {
  if (saving.value || uploading.value || transcriptSubmitting.value)
    return false;
  if (!hasDraft.value && !hasUploadDraft.value && !writeUncertain.value)
    return true;
  const scope = epoch;
  try {
    await ElMessageBox.confirm(t("teach.resourcePreparation.discardDraft"));
    return current(scope);
  } catch {
    return false;
  }
});

watch(
  () => [auth.accountRevision, auth.profile?.id, auth.isAuthenticated],
  async () => {
    epoch++;
    resourceRequest++;
    sectionRequest++;
    editRequest++;
    dialogVersion++;
    courses.value = [];
    resources.value = [];
    sections.value = [];
    editSections.value = [];
    editSectionsError.value = "";
    editSectionsLoading.value = false;
    setCourseSelection(null);
    selectedSectionId.value = null;
    showEditDialog.value = false;
    showTranscriptDialog.value = false;
    editingResource.value = null;
    transcriptResource.value = null;
    transcriptForm.title = "";
    transcriptForm.content = "";
    Object.assign(resourceForm, {
      courseId: null,
      sectionId: null,
      type: "pdf",
      url: "",
      size: null,
    });
    clearUploadQueue();
    saving.value = false;
    transcriptSubmitting.value = false;
    pending.clear();
    writeUncertain.value = false;
    otherWriteUncertain = false;
    subtitleUploadResource.value = null;
    loadError.value = "";
    coursesError.value = "";
    if (auth.isAuthenticated) {
      const scope = epoch;
      await loadCourses();
      if (!current(scope)) return;
      await loadCourseResources();
    }
  },
  { flush: "sync" },
);

onMounted(async () => {
  window.addEventListener("beforeunload", protectDraft);
  if (auth.isAuthenticated) {
    const scope = epoch;
    await loadCourses();
    if (!current(scope)) return;
    await loadCourseResources();
  }
});

onBeforeUnmount(() => {
  disposed = true;
  epoch++;
  clearUploadQueue();
  pending.clear();
  writeUncertain.value = false;
  window.removeEventListener("beforeunload", protectDraft);
});

  return {
    t,
    router,
    route,
    auth,
    epoch,
    courseLoadRequest,
    resourceRequest,
    sectionRequest,
    editRequest,
    dialogVersion,
    disposed,
    editBaseline,
    transcriptBaseline,
    current,
    loading,
    loadError,
    coursesError,
    sectionsLoading,
    sectionsError,
    editSectionsLoading,
    editSectionsError,
    uploading,
    uploadQueue,
    uploadRecoveryError,
    uploadGeneration,
    uploadEntryKey,
    uploadAbort,
    selectedUploadFiles,
    hasUploadDraft,
    clearUploadQueue,
    pending,
    writeUncertain,
    otherWriteUncertain,
    readbackReady,
    hasDraft,
    unknownWrite,
    canMutate,
    uncertainMessage,
    markFailure,
    inspectUnknown,
    syncUploadRecords,
    recoverUploads,
    handleRecoveredUpload,
    closeDialog,
    resources,
    courses,
    sections,
    editSections,
    selectedCourseId,
    managingCourseSelection,
    setCourseSelection,
    selectedSectionId,
    fileInput,
    subtitleFileInput,
    showEditDialog,
    editingResource,
    saving,
    showTranscriptDialog,
    transcriptResource,
    transcriptSubmitting,
    subtitleUploadResource,
    resourceForm,
    transcriptForm,
    UNASSIGNED_SECTION_VALUE,
    DOCUMENT_TYPES,
    VIDEO_TYPES,
    AUDIO_TYPES,
    IMAGE_TYPES,
    SUBTITLE_TYPES,
    INDEXABLE_TYPES,
    resourceTypeOptions,
    formatDate,
    formatFileSize,
    extractFileName,
    resolveResourceUrl,
    resolveSameOriginFilesPath,
    normalizeResource,
    getTypeIcon,
    getTypeClass,
    triggerUpload,
    resourceExt,
    resourceSupportsIndex,
    resourceSupportsTranscript,
    knowledgeTagType,
    knowledgeLabel,
    filteredResources,
    resourceMetrics,
    resolveResourceType,
    normalizeIndexingStatus,
    getUploadIndexingStatus,
    notifyUploadOutcome,
    loadSections,
    loadEditSections,
    handleUpload,
    retryUpload,
    resumeUpload,
    uploadEntries,
    triggerSubtitleFileImport,
    handleSubtitleFileImport,
    reindexKnowledge,
    openTranscriptDialog,
    submitTranscript,
    downloadResource,
    deleteResource,
    loadResources,
    loadCourses,
    openEditDialog,
    handleEditCourseChange,
    saveResource,
    loadCourseResources,
    retryWorkspace,
    protectDraft,
  };
}
