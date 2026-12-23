import { computed, onMounted, reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import dayjs from "dayjs";
import { ElMessageBox } from "element-plus";
import {
  FileText,
  FolderOpen,
  Headphones,
  ImageIcon,
  Play,
  Search,
  Upload,
} from "lucide-vue-next";
import http from "@/api/http";
import notify from "@/utils/notify";
import { openProtectedAsset } from "@/utils/protectedAsset";
import { useEpSize } from "@/hooks/useEpSize";

export function useAdminResources() {
const { t } = useI18n();

const fileInput = ref(null);

const loading = ref(false);

const saving = ref(false);

const resources = ref([]);

const courses = ref([]);

const sections = ref([]);

const editSections = ref([]);

const selectedCourseId = ref(null);

const selectedSectionId = ref(null);

const selectedType = ref("");

const searchQuery = ref("");

const showEditDialog = ref(false);

const editingResource = ref(null);

const { isCompact } = useEpSize();

const resourceForm = reactive({
  courseId: null,
  sectionId: null,
  type: "PDF",
  url: "",
  size: 0,
});

const resourceTypeOptions = computed(() => [
  { value: "PDF", label: t("admin.resources.manager.types.pdf") },
  { value: "DOC", label: t("admin.resources.manager.types.document") },
  { value: "PPT", label: t("admin.resources.manager.types.presentation") },
  { value: "TXT", label: t("admin.resources.manager.types.text") },
  { value: "MD", label: t("admin.resources.manager.types.markdown") },
  { value: "VIDEO", label: t("admin.resources.manager.types.video") },
  { value: "AUDIO", label: t("admin.resources.manager.types.audio") },
  { value: "IMAGE", label: t("admin.resources.manager.types.image") },
  { value: "SRT", label: t("admin.resources.manager.types.subtitle") },
  { value: "VTT", label: t("admin.resources.manager.types.subtitle") },
]);

const resourceActionFixed = computed(() => (isCompact.value ? false : "right"));

const filteredResources = computed(() => {
  const keyword = searchQuery.value.trim().toLowerCase();
  return resources.value.filter((item) => {
    const matchesCourse = selectedCourseId.value
      ? Number(item.courseId) === Number(selectedCourseId.value)
      : true;
    const matchesSection = selectedSectionId.value
      ? Number(item.sectionId) === Number(selectedSectionId.value)
      : true;
    const matchesType = selectedType.value
      ? item.type === selectedType.value
      : true;
    const haystack = [
      item.displayName,
      item.courseTitle,
      item.sectionTitle,
      item.url,
    ]
      .filter(Boolean)
      .join(" ")
      .toLowerCase();
    const matchesKeyword = !keyword || haystack.includes(keyword);
    return matchesCourse && matchesSection && matchesType && matchesKeyword;
  });
});

const summaryCards = computed(() => {
  const total = resources.value.length;
  const bound = resources.value.filter((item) => item.sectionId).length;
  const types = new Set(
    resources.value.map((item) => item.type).filter(Boolean),
  ).size;
  const coursesCount = new Set(
    resources.value.map((item) => item.courseId).filter(Boolean),
  ).size;
  return [
    {
      label: t("admin.resources.manager.summary.total.label"),
      value: total,
      hint: t("admin.resources.manager.summary.total.hint"),
    },
    {
      label: t("admin.resources.manager.summary.bound.label"),
      value: bound,
      hint: t("admin.resources.manager.summary.bound.hint"),
    },
    {
      label: t("admin.resources.manager.summary.types.label"),
      value: types,
      hint: t("admin.resources.manager.summary.types.hint"),
    },
    {
      label: t("admin.resources.manager.summary.courses.label"),
      value: coursesCount,
      hint: t("admin.resources.manager.summary.courses.hint"),
    },
  ];
});

const formatDate = (value) => (value ? dayjs(value).format("YYYY-MM-DD") : "-");

const getTypeIcon = (type) =>
  ({ VIDEO: Play, AUDIO: Headphones, IMAGE: ImageIcon })[type] || FileText;

const getTypeLabel = (type) =>
  ({
    VIDEO: t("admin.resources.manager.types.video"),
    AUDIO: t("admin.resources.manager.types.audio"),
    IMAGE: t("admin.resources.manager.types.image"),
    PDF: t("admin.resources.manager.types.pdf"),
    DOC: t("admin.resources.manager.types.document"),
    PPT: t("admin.resources.manager.types.presentation"),
    TXT: t("admin.resources.manager.types.text"),
    MD: t("admin.resources.manager.types.markdown"),
    SRT: t("admin.resources.manager.types.subtitle"),
    VTT: t("admin.resources.manager.types.subtitle"),
  })[type] || t("admin.resources.manager.types.document");

const RESOURCE_TYPE_BY_EXTENSION = {
  pdf: "PDF",
  doc: "DOC",
  docx: "DOC",
  ppt: "PPT",
  pptx: "PPT",
  txt: "TXT",
  md: "MD",
  mp4: "VIDEO",
  webm: "VIDEO",
  mov: "VIDEO",
  avi: "VIDEO",
  mp3: "AUDIO",
  wav: "AUDIO",
  ogg: "AUDIO",
  png: "IMAGE",
  jpg: "IMAGE",
  jpeg: "IMAGE",
  gif: "IMAGE",
  webp: "IMAGE",
  srt: "SRT",
  vtt: "VTT",
};

const RESOURCE_TYPE_ALIASES = {
  VIDEO: "VIDEO",
  AUDIO: "AUDIO",
  IMAGE: "IMAGE",
  PDF: "PDF",
  DOC: "DOC",
  DOCX: "DOC",
  DOCUMENT: "DOC",
  WORD: "DOC",
  PPT: "PPT",
  PPTX: "PPT",
  PRESENTATION: "PPT",
  TXT: "TXT",
  TEXT: "TXT",
  MD: "MD",
  MARKDOWN: "MD",
  SRT: "SRT",
  VTT: "VTT",
  MP4: "VIDEO",
  WEBM: "VIDEO",
  MOV: "VIDEO",
  AVI: "VIDEO",
  MP3: "AUDIO",
  WAV: "AUDIO",
  OGG: "AUDIO",
  PNG: "IMAGE",
  JPG: "IMAGE",
  JPEG: "IMAGE",
  GIF: "IMAGE",
  WEBP: "IMAGE",
};

const resourceNameCandidates = (item = {}) =>
  [
    item.fileName,
    item.originalName,
    item.name,
    item.displayName,
    item.title,
    item.url,
    item.fileUrl,
    item.filePath,
    item.path,
    item.objectKey,
    item.sourceUrl,
  ].filter(Boolean);

const inferTypeFromExtension = (item = {}) => {
  for (const value of resourceNameCandidates(item)) {
    const cleaned = String(value).split("?")[0].split("#")[0];
    const ext = cleaned.includes(".")
      ? cleaned.split(".").pop()?.toLowerCase()
      : "";
    if (RESOURCE_TYPE_BY_EXTENSION[ext]) return RESOURCE_TYPE_BY_EXTENSION[ext];
  }
  return "";
};

const inferTypeFromMime = (item = {}) => {
  const mime = String(
    item?.mimeType ||
      item?.contentType ||
      item?.mime_type ||
      item?.content_type ||
      "",
  ).toLowerCase();
  if (mime.startsWith("video/")) return "VIDEO";
  if (mime.startsWith("audio/")) return "AUDIO";
  if (mime.startsWith("image/")) return "IMAGE";
  if (mime.includes("pdf")) return "PDF";
  if (mime.includes("presentation") || mime.includes("powerpoint"))
    return "PPT";
  if (mime.includes("word") || mime.includes("document")) return "DOC";
  if (mime.includes("markdown")) return "MD";
  if (mime.startsWith("text/")) return "TXT";
  return "";
};

const normalizeExplicitResourceType = (item = {}) => {
  const value =
    item?.type ||
    item?.resourceType ||
    item?.resource_type ||
    item?.kind ||
    item?.category ||
    "";
  const normalized = String(value).trim().toUpperCase();
  return RESOURCE_TYPE_ALIASES[normalized] || "";
};

const inferResourceType = (item = {}) => {
  return (
    inferTypeFromExtension(item) ||
    inferTypeFromMime(item) ||
    normalizeExplicitResourceType(item) ||
    "DOC"
  );
};

const formatFileSize = (size) => {
  const value = Number(size);
  if (!Number.isFinite(value) || value <= 0) return "0 B";
  if (value < 1024) return `${value} B`;
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`;
  return `${(value / (1024 * 1024)).toFixed(1)} MB`;
};

const extractFileName = (url) => {
  const raw = String(url || "");
  if (!raw) return t("admin.resources.manager.fallbacks.untitledResource");
  const index = raw.lastIndexOf("/");
  return index >= 0 ? raw.slice(index + 1) : raw;
};

const resolveResourceUrl = (resource = {}) =>
  String(resource?.url || resource?.fileUrl || resource?.filePath || "").trim();

const resolveSameOriginFilesUrl = (rawUrl) => {
  if (!rawUrl) return "";
  try {
    const parsed = new window.URL(rawUrl, window.location.origin);
    if (
      parsed.origin === window.location.origin &&
      parsed.pathname.startsWith("/files/")
    ) {
      return `${parsed.pathname}${parsed.search}${parsed.hash}`;
    }
  } catch (error) {
    console.warn("[AdminResources] resource URL normalization failed", error);
  }
  return "";
};

const normalizeCourseList = (payload) => {
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload?.records)) return payload.records;
  return [];
};

const normalizeResourceList = (payload) => {
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload?.records)) return payload.records;
  return [];
};

const normalizeResource = (item, sectionLookup = new Map()) => ({
  ...item,
  type: inferResourceType(item),
  displayName:
    item?.fileName ||
    item?.originalName ||
    item?.name ||
    item?.displayName ||
    item?.title ||
    extractFileName(item?.url || item?.fileUrl || item?.filePath),
  sizeLabel: formatFileSize(item?.size),
  sectionTitle: item?.sectionId
    ? sectionLookup.get(Number(item.sectionId)) ||
      t("admin.resources.manager.fallbacks.sectionNumber", {
        id: item.sectionId,
      })
    : t("admin.resources.manager.fallbacks.unboundSection"),
});

const loadSections = async (courseId = selectedCourseId.value) => {
  const resolvedCourseId = Number(courseId);
  if (!Number.isFinite(resolvedCourseId) || resolvedCourseId <= 0) {
    sections.value = [];
    return;
  }
  try {
    const { data } = await http.get(
      `/api/courses/${resolvedCourseId}/sections`,
      { silentHttpError: true },
    );
    sections.value = Array.isArray(data?.data) ? data.data : [];
  } catch (error) {
    sections.value = [];
    console.warn("[AdminResources] sections load failed", error);
  }
};

const loadEditSections = async (courseId) => {
  const resolvedCourseId = Number(courseId);
  if (!Number.isFinite(resolvedCourseId) || resolvedCourseId <= 0) {
    editSections.value = [];
    return;
  }
  try {
    const { data } = await http.get(
      `/api/courses/${resolvedCourseId}/sections`,
      { silentHttpError: true },
    );
    editSections.value = Array.isArray(data?.data) ? data.data : [];
  } catch (error) {
    editSections.value = [];
    console.warn("[AdminResources] edit sections load failed", error);
  }
};

const loadCourses = async () => {
  try {
    const { data } = await http.get("/api/courses", {
      params: { page: 1, size: 100 },
      silentHttpError: true,
    });
    courses.value = normalizeCourseList(data?.data);
  } catch (error) {
    courses.value = [];
    console.warn("[AdminResources] courses load failed", error);
  }
};

const loadResources = async () => {
  loading.value = true;
  try {
    const params = selectedCourseId.value
      ? { courseId: selectedCourseId.value }
      : undefined;
    const { data } = await http.get("/api/resources", {
      params,
      silentHttpError: true,
    });
    const sectionLookup = new Map();
    sections.value.forEach((item) =>
      sectionLookup.set(
        Number(item.id),
        item.title || t("admin.resources.manager.fallbacks.unnamedSection"),
      ),
    );
    resources.value = normalizeResourceList(data?.data).map((item) =>
      normalizeResource(item, sectionLookup),
    );
  } catch (error) {
    resources.value = [];
    console.warn("[AdminResources] resources load failed", error);
  } finally {
    loading.value = false;
  }
};

const triggerUpload = () => fileInput.value?.click();

const resolveResourceType = (file) => {
  const mime = String(file?.type || "").toLowerCase();
  const ext = String(file?.name || "")
    .split(".")
    .pop()
    ?.toLowerCase();
  if (ext === "pdf") return "PDF";
  if (ext === "doc" || ext === "docx") return "DOC";
  if (ext === "ppt" || ext === "pptx") return "PPT";
  if (ext === "txt") return "TXT";
  if (ext === "md") return "MD";
  if (["mp4", "webm", "mov", "avi"].includes(ext)) return "VIDEO";
  if (["mp3", "wav", "ogg"].includes(ext)) return "AUDIO";
  if (["png", "jpg", "jpeg", "gif", "webp"].includes(ext)) return "IMAGE";
  if (ext === "srt") return "SRT";
  if (ext === "vtt") return "VTT";
  if (mime.startsWith("video/")) return "VIDEO";
  if (mime.startsWith("audio/")) return "AUDIO";
  if (mime.startsWith("image/")) return "IMAGE";
  return "PDF";
};

const handleUpload = async (event) => {
  const files = event.target.files;
  if (!files.length) return;
  if (!selectedCourseId.value) {
    notify.warning(
      t("admin.resources.manager.messages.selectCourseBeforeUpload"),
    );
    event.target.value = "";
    return;
  }
  try {
    // File validation constants
    const MAX_FILE_SIZE = 100 * 1024 * 1024; // 100MB
    const ALLOWED_TYPES = [
      "application/pdf",
      "video/mp4",
      "video/webm",
      "video/quicktime",
      "audio/mpeg",
      "audio/wav",
      "audio/ogg",
      "image/jpeg",
      "image/png",
      "image/gif",
      "image/webp",
      "application/msword",
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
      "application/vnd.ms-powerpoint",
      "application/vnd.openxmlformats-officedocument.presentationml.presentation",
      "text/plain",
      "text/markdown",
    ];

    // Validate each file before upload
    for (const file of files) {
      // Size validation
      if (file.size > MAX_FILE_SIZE) {
        notify.error(
          t("admin.resources.errors.fileTooLarge", {
            name: file.name,
            size: Math.round(file.size / 1024 / 1024),
          }),
        );
        event.target.value = "";
        return;
      }

      // MIME type validation (skip for empty type as browser may not set it for some files)
      if (file.type && !ALLOWED_TYPES.includes(file.type)) {
        notify.error(
          t("admin.resources.errors.invalidFileType", {
            name: file.name,
            type: file.type,
          }),
        );
        event.target.value = "";
        return;
      }

      // Filename sanitization
      const originalName = file.name;
      const safeName = originalName
        .replace(/[^a-zA-Z0-9\u4e00-\u9fa5._-]/g, "_")
        .substring(0, 255);
      if (safeName !== originalName) {
        console.warn(
          `[Upload] Filename sanitized: ${originalName} -> ${safeName}`,
        );
      }
    }

    // Upload validated files
    const results = [];
    for (const file of files) {
      try {
        const formData = new FormData();
        formData.append("file", file);
        formData.append("courseId", String(selectedCourseId.value));
        formData.append("type", resolveResourceType(file));
        if (selectedSectionId.value) {
          formData.append("sectionId", String(selectedSectionId.value));
        }
        await http.post("/api/resources/upload", formData);
        results.push({ file: file.name, status: "success" });
      } catch (fileError) {
        results.push({
          file: file.name,
          status: "error",
          error:
            fileError?.response?.data?.msg ||
            t("admin.resources.manager.messages.uploadFailed"),
        });
      }
    }

    // Show summary
    const successCount = results.filter((r) => r.status === "success").length;
    const failedCount = results.length - successCount;

    if (failedCount === 0) {
      notify.success(t("admin.resources.manager.messages.uploadSuccess"));
    } else if (successCount === 0) {
      notify.error(t("admin.resources.manager.messages.uploadFailed"));
    } else {
      notify.warning(
        t("admin.resources.errors.uploadPartial", {
          success: successCount,
          failed: failedCount,
        }),
      );
    }

    await loadResources();
  } catch (error) {
    notify.error(
      error?.response?.data?.msg ||
        t("admin.resources.manager.messages.uploadFailed"),
    );
  }
  event.target.value = "";
};

const downloadResource = async (resource) => {
  const safeUrl = resolveSameOriginFilesUrl(resolveResourceUrl(resource));
  if (safeUrl) {
    try {
      await openProtectedAsset(safeUrl);
    } catch (error) {
      notify.error(
        error?.response?.data?.msg ||
          t("admin.resources.manager.messages.externalResourceUnavailable"),
      );
    }
    return;
  }
  notify.warning(
    t("admin.resources.manager.messages.externalResourceUnavailable"),
  );
};

const deleteResource = async (id) => {
  try {
    await ElMessageBox.confirm(
      t("admin.resources.manager.actions.confirmDelete"),
      t("admin.resources.manager.actions.delete"),
      {
        confirmButtonText: t("admin.resources.manager.actions.delete"),
        cancelButtonText: t("common.cancel"),
        type: "warning",
        autofocus: false,
      },
    );
  } catch {
    return;
  }
  try {
    await http.delete(`/api/resources/${id}`);
    notify.success(t("admin.resources.manager.messages.deleteSuccess"));
    await loadResources();
  } catch (error) {
    notify.error(
      error?.response?.data?.msg ||
        t("admin.resources.manager.messages.deleteFailed"),
    );
  }
};

const openEditDialog = async (resource) => {
  editingResource.value = resource;
  Object.assign(resourceForm, {
    courseId: resource.courseId || null,
    sectionId: resource.sectionId || null,
    type: resource.type || "PDF",
    url: resource.url || "",
    size: Number(resource.size) || 0,
  });
  await loadEditSections(resource.courseId);
  showEditDialog.value = true;
};

const handleEditCourseChange = async (courseId) => {
  resourceForm.sectionId = null;
  await loadEditSections(courseId);
};

const saveResource = async () => {
  if (!editingResource.value?.id) return;
  if (!resourceForm.courseId) {
    notify.warning(
      t("admin.resources.manager.messages.selectCourseBeforeSave"),
    );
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
    notify.success(t("admin.resources.manager.messages.updateSuccess"));
    showEditDialog.value = false;
    await Promise.all([
      loadSections(selectedCourseId.value || resourceForm.courseId),
      loadResources(),
    ]);
  } catch (error) {
    notify.error(
      error?.response?.data?.msg ||
        t("admin.resources.manager.messages.updateFailed"),
    );
  } finally {
    saving.value = false;
  }
};

watch(selectedCourseId, async (value) => {
  selectedSectionId.value = null;
  await loadSections(value);
  await loadResources();
});

onMounted(async () => {
  await loadCourses();
  if (courses.value.length && !selectedCourseId.value) {
    selectedCourseId.value = courses.value[0].id;
  } else {
    await loadSections();
    await loadResources();
  }
});

  return {
    t,
    fileInput,
    loading,
    saving,
    resources,
    courses,
    sections,
    editSections,
    selectedCourseId,
    selectedSectionId,
    selectedType,
    searchQuery,
    showEditDialog,
    editingResource,
    isCompact,
    resourceForm,
    resourceTypeOptions,
    resourceActionFixed,
    filteredResources,
    summaryCards,
    formatDate,
    getTypeIcon,
    getTypeLabel,
    RESOURCE_TYPE_BY_EXTENSION,
    RESOURCE_TYPE_ALIASES,
    resourceNameCandidates,
    inferTypeFromExtension,
    inferTypeFromMime,
    normalizeExplicitResourceType,
    inferResourceType,
    formatFileSize,
    extractFileName,
    resolveResourceUrl,
    resolveSameOriginFilesUrl,
    normalizeCourseList,
    normalizeResourceList,
    normalizeResource,
    loadSections,
    loadEditSections,
    loadCourses,
    loadResources,
    triggerUpload,
    resolveResourceType,
    handleUpload,
    downloadResource,
    deleteResource,
    openEditDialog,
    handleEditCourseChange,
    saveResource,
  };
}
