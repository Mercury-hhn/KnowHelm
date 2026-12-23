import { ref, computed, watch, nextTick, onBeforeUnmount } from "vue";
import { useI18n } from "vue-i18n";
import {
  useRoute,
  useRouter,
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
} from "vue-router";
import http from "../../api/http";
import dayjs from "dayjs";
import {
  ChevronLeft,
  User,
  FileText,
  Timer,
  BookOpen,
  ArrowDown,
  ChevronRight,
  Play,
  Headphones,
  ImageIcon,
  Link as LinkIcon,
  FolderOpen,
  Pencil,
  CheckSquare,
  Check,
  Clock,
  Bell,
  Sparkles,
  Share2,
  Search,
  MessageSquare,
  Star,
  Target,
  Trash2,
} from "lucide-vue-next";
import notify, { confirmAction } from "../../utils/notify";
import { useAuthStore } from "@/store/auth";

export const COURSEDETAIL_CONTEXT_KEY = Symbol("CourseDetailContext");

export function useCourseDetail() {
const route = useRoute();

const router = useRouter();

const auth = useAuthStore();

const { t } = useI18n();

const courseId = computed(() => route.params.id);

const accountScope = computed(() => {
  const id = auth.profile?.id ?? auth.profile?.userId;
  return auth.token && id != null
    ? `${id}:${auth.profile?.role || ""}:${auth.accountRevision ?? 0}`
    : "";
});

const resolvedCourseId = computed(() => Number(courseId.value));

const showStudyTools = computed(() => auth.isStudent || auth.isTeacher);

const availableStudyTools = computed(() => {
  const tools = [];
  if (auth.hasRole("STUDENT")) {
    tools.push({
      key: "guided",
      label: t("courseDetailPage.guidedLearning.title"),
    });
    tools.push({
      key: "path",
      label: t("courseDetailPage.learningPath.title"),
    });
    tools.push({
      key: "knowledge",
      label: t("courseDetailPage.knowledge.title"),
    });
  }
  if (auth.isStudent || auth.isTeacher) {
    tools.push({ key: "audio", label: t("courseDetailPage.audio.title") });
  }
  return tools;
});

const loading = ref(true);

const course = ref({});

const sections = ref([]);

const assignments = ref([]);

const courseQuizzes = ref([]);

const notices = ref([]);

const progress = ref(null);

const expandedSections = ref([]);

const isEnrolled = ref(false);

const enrollmentLoaded = ref(false);

const enrollmentLoading = ref(false);

const learningPath = ref(null);

const learningPathLoading = ref(false);

const learningPathUpdating = ref(false);

const studyToolsOpen = ref(false);

const activeStudyTool = ref("guided");

const knowledgeGraphVisible = ref(false);

const knowledgeSearchQuery = ref("");

const knowledgeSearchLoading = ref(false);

const knowledgeSearchResults = ref([]);

const knowledgeSearchState = ref("idle");

const knowledgeGraphRef = ref(null);

const commentsLoading = ref(false);

const commentSubmitting = ref(false);

const comments = ref([]);

const commentsTotal = ref(0);

const commentsPage = ref(1);

const commentsPageSize = 6;

const commentDraft = ref("");

const communityExpanded = ref(false);

const ratingLoading = ref(false);

const ratingSubmitting = ref(false);

const ratingScore = ref(0);

const ratingInfo = ref({ average: 0, count: 0, userScore: null });

const pageError = ref("");

const detailSyncError = ref(false);

const enrollmentWriteConfirmed = ref(false);

const localErrors = ref({});

let commentsRequestVersion = 0;

const enrollmentError = ref(false);

const backToCourses = computed(() => {
  const value = route.query.returnTo;
  return typeof value === "string" &&
    (value === "/courses" || value.startsWith("/courses?"))
    ? value
    : "/courses";
});

const courseStats = ref({ enrollCount: null, finishRate: null });

const selectedSectionId = ref(null);

const guidedLearningVisible = ref(false);

const selectedSection = computed(() => {
  const selectedId = Number(selectedSectionId.value);
  if (!Number.isFinite(selectedId) || selectedId <= 0) {
    return null;
  }
  return sections.value.find((item) => Number(item?.id) === selectedId) || null;
});

const firstGuidedSection = computed(
  () =>
    sections.value.find(
      (item) => Array.isArray(item?.resources) && item.resources.length,
    ) ||
    sections.value[0] ||
    null,
);

const studyToolsHint = computed(() => {
  if (selectedSection.value?.title) {
    return `${selectedSection.value.title} · ${t("courseDetailPage.guidedLearning.desc")}`;
  }
  return t("courseDetailPage.tools.description");
});

const currentUserId = computed(() => {
  const candidates = [
    auth.profile?.id,
    auth.profile?.userId,
    auth.profile?.user_id,
  ];
  for (const item of candidates) {
    const parsed = Number(item);
    if (Number.isFinite(parsed) && parsed > 0) {
      return parsed;
    }
  }
  return null;
});

const ratingDisplay = computed(() => {
  const average = Number(ratingInfo.value?.average);
  return Number.isFinite(average) && average > 0
    ? `${average.toFixed(1)} / 5`
    : t("courseDetailPage.rating.none");
});

const ratingHint = computed(() => {
  if (!auth.isAuthenticated) {
    return t("courseDetailPage.rating.loginHint");
  }
  if (ratingInfo.value?.userScore) {
    return t("courseDetailPage.rating.userHint", {
      score: ratingInfo.value.userScore,
    });
  }
  return ratingScore.value
    ? t("courseDetailPage.rating.pendingHint", { score: ratingScore.value })
    : t("courseDetailPage.rating.clickHint");
});

const courseEnrollCount = computed(() => {
  const statsCount = Number(courseStats.value?.enrollCount ?? NaN);
  if (Number.isFinite(statsCount) && statsCount >= 0) {
    return statsCount;
  }
  return course.value?.enrollCount ?? t("studentCoursesPage.workspace.unknown");
});

const courseFinishRateText = computed(() => {
  const finishRate = Number(courseStats.value?.finishRate ?? NaN);
  if (!Number.isFinite(finishRate)) {
    return t("studentCoursesPage.workspace.unknown");
  }
  return `${Math.round(finishRate)}%`;
});

const podcastPreviewText = computed(() => {
  const fragments = [];
  const description = String(course.value?.description || "").trim();
  if (description) {
    fragments.push(description);
  }

  const sectionSummary = sections.value
    .slice(0, 3)
    .map((section, index) => {
      const title = String(section?.title || "").trim();
      const resources = (section?.resources || [])
        .slice(0, 2)
        .map((resource) => String(resource?.title || "").trim())
        .filter(Boolean)
        .join("、");
      if (!title) {
        return "";
      }
      return resources
        ? `${index + 1}. ${title}：${resources}`
        : `${index + 1}. ${title}`;
    })
    .filter(Boolean)
    .join("\n");

  if (sectionSummary) {
    fragments.push(sectionSummary);
  }

  return fragments.join("\n\n").slice(0, 320);
});

const coursePodcastTitle = computed(() => {
  const title = String(course.value?.title || "").trim();
  return title
    ? `${title} · ${t("courseDetailPage.audio.titleSuffix")}`
    : t("courseDetailPage.audio.fallbackTitle");
});

const teacherInfoReady = computed(() =>
  Boolean(String(course.value?.teacherName || "").trim()),
);

const commentDraftLength = computed(
  () => String(commentDraft.value || "").length,
);

const communityPreview = computed(() => comments.value.slice(0, 2));

const latestCommunityItem = computed(() => communityPreview.value[0] || null);

const communityToggleLabel = computed(() =>
  t("courseDetailPage.community.openDiscussion"),
);

const latestCommunityExcerpt = computed(() => {
  const content = String(latestCommunityItem.value?.content || "").trim();
  if (!content) {
    return t("courseDetailPage.community.noContent");
  }
  return content.length > 88 ? `${content.slice(0, 88)}...` : content;
});

const learningPathReason = computed(() => {
  const rawReason = String(learningPath.value?.aiReason || "")
    .replace(/\s+/g, " ")
    .trim();
  if (!rawReason) {
    return "";
  }
  return rawReason.length > 120 ? `${rawReason.slice(0, 117)}...` : rawReason;
});

const nextPathNode = computed(() => {
  const nodes = learningPath.value?.path;
  if (!Array.isArray(nodes)) {
    return null;
  }
  return nodes.find((node) => node && node.status !== "mastered") || null;
});

const learningPathProgressColor = computed(() => {
  const p = learningPath.value?.progressPercent || 0;
  if (p >= 80) return "var(--color-success)";
  if (p >= 50) return "var(--color-warning)";
  return "var(--primary)";
});

watch(
  availableStudyTools,
  (tools) => {
    if (!tools.length) {
      activeStudyTool.value = "";
      return;
    }
    if (!tools.some((item) => item.key === activeStudyTool.value)) {
      activeStudyTool.value = tools[0].key;
    }
  },
  { immediate: true },
);

const openKnowledgeGraph = () => {
  knowledgeGraphVisible.value = true;
};

const getKnowledgeTypeLabel = (type) => {
  const normalized = String(type || "")
    .trim()
    .toLowerCase();
  const key = normalized || "default";
  const translated = t(`courseDetailPage.knowledge.typeLabels.${key}`);
  if (translated !== `courseDetailPage.knowledge.typeLabels.${key}`) {
    return translated;
  }
  return t("courseDetailPage.knowledge.typeLabels.default");
};

const handleKnowledgeSearch = async () => {
  const loadId = activeLoadId;
  if (!isCurrentLoad(loadId)) return;
  const query = String(knowledgeSearchQuery.value || "").trim();
  const targetCourseId = resolvedCourseId.value;
  if (!query || !Number.isFinite(targetCourseId) || targetCourseId <= 0) {
    knowledgeSearchResults.value = [];
    knowledgeSearchState.value = "idle";
    return;
  }

  knowledgeSearchLoading.value = true;
  knowledgeSearchState.value = "loading";
  try {
    const { data } = await http.get("/knowledge-graph/search", {
      params: {
        courseId: targetCourseId,
        query,
        limit: 10,
      },
      timeout: 8000,
      ...requestConfig(),
    });
    if (!isCurrentLoad(loadId)) return;
    knowledgeSearchResults.value = Array.isArray(data?.data) ? data.data : [];
    knowledgeSearchState.value = knowledgeSearchResults.value.length
      ? "done"
      : "empty";
  } catch (e) {
    if (!isCurrentLoad(loadId)) return;
    knowledgeSearchResults.value = [];
    knowledgeSearchState.value = "error";
    console.warn("Failed to search knowledge graph:", e);
    notify.warning(
      e?.response?.data?.msg || t("courseDetailPage.knowledge.searchFailed"),
    );
  } finally {
    if (isCurrentLoad(loadId)) knowledgeSearchLoading.value = false;
  }
};

const focusKnowledgeResult = async (item) => {
  const loadId = activeLoadId;
  const id = item?.id;
  if (id === undefined || id === null) {
    return;
  }
  knowledgeGraphVisible.value = true;
  await nextTick();

  const tryFocus = async (attempt = 0) => {
    if (!isCurrentLoad(loadId)) return;
    const focused = await knowledgeGraphRef.value?.focusNode?.(id);
    if (!isCurrentLoad(loadId) || focused || attempt >= 15) {
      return;
    }
    window.setTimeout(() => void tryFocus(attempt + 1), 200);
  };

  void tryFocus(0);
};

const handleKnowledgeJump = async (payload) => {
  const sectionId = Number(payload?.sectionId);
  const resourceId = Number(payload?.resourceId);

  knowledgeGraphVisible.value = false;
  await nextTick();

  const isValidId = (value) => Number.isFinite(value) && value > 0;

  const findResourceById = (id) => {
    for (const section of sections.value || []) {
      const resources = section?.resources || [];
      const found = resources.find((res) => Number(res?.id) === id);
      if (found) {
        return { section, resource: found };
      }
    }
    return null;
  };

  if (isValidId(sectionId)) {
    await focusSectionById(sectionId, activeLoadId);
    if (isValidId(resourceId)) {
      const located = findResourceById(resourceId);
      if (located?.resource) {
        openResource(located.resource, located.section);
        return;
      }
      notify.info(t("courseDetailPage.knowledge.sectionResourceMissing"));
    }
    return;
  }

  if (isValidId(resourceId)) {
    const located = findResourceById(resourceId);
    if (located?.section) {
      await focusSectionById(Number(located.section.id), activeLoadId);
    }
    if (located?.resource) {
      openResource(located.resource, located.section);
      return;
    }
    notify.info(t("courseDetailPage.knowledge.courseResourceMissing"));
  }
};

let activeLoadId = 0;

let loadController;

let disposed = false;

const isCurrentLoad = (loadId) =>
  !disposed && loadId === activeLoadId && Boolean(accountScope.value);

const requestConfig = () => ({
  signal: loadController?.signal,
  silentHttpError: true,
});

const assignmentLink = (item) => {
  if (auth.isTeacher) return `/teach/assignments/${item.id}`;
  if (auth.isAdmin) return `/admin/assignments/${item.id}`;
  return { path: "/assignments", query: { assignmentId: String(item.id) } };
};

const quizLink = (quiz) => {
  if (auth.isTeacher || auth.isAdmin) return `/teach/quiz/${quiz.id}`;
  return `/quiz/${quiz.id}/attempt`;
};

const heroGradients = [
  "linear-gradient(135deg, #12313f 0%, #20586f 54%, #8a5c2b 100%)",
  "linear-gradient(135deg, #173943 0%, #276f84 58%, #6f858d 100%)",
  "linear-gradient(135deg, #16445a 0%, #2f849b 52%, #a7672a 100%)",
  "linear-gradient(135deg, #102936 0%, #1f6b7d 55%, #596b74 100%)",
];

const heroGradient = computed(() => {
  const id = Number(courseId.value);
  if (!Number.isFinite(id)) {
    return heroGradients[0];
  }
  return heroGradients[Math.abs(id) % heroGradients.length];
});

const totalResources = computed(() =>
  sections.value.reduce((sum, s) => sum + (s.resources?.length || 0), 0),
);

const goToPodcastStudio = (autoOpen = false) => {
  const targetCourseId = resolvedCourseId.value;
  const query = {};

  if (Number.isFinite(targetCourseId) && targetCourseId > 0) {
    query.courseId = String(targetCourseId);
  }

  const title = coursePodcastTitle.value;
  if (title) {
    query.title = title;
  }

  const content = podcastPreviewText.value;
  if (content) {
    query.content = content;
  }

  if (autoOpen) {
    query.autoOpen = "1";
  }

  router.push({ path: "/podcasts", query });
};

const getStatusLabel = (status) => {
  if (typeof status === "number") {
    if (status === 1) return t("courseDetailPage.status.active");
    if (status === 0) return t("courseDetailPage.status.pending");
  }
  const labels = {
    ACTIVE: t("courseDetailPage.status.active"),
    COMPLETED: t("courseDetailPage.status.completed"),
    PENDING: t("courseDetailPage.status.pending"),
  };
  return labels[status] || t("courseDetailPage.status.active");
};

const getStatusClass = (status) => {
  if (typeof status === "number") {
    return status === 1 ? "active" : "pending";
  }
  const normalized = String(status || "ACTIVE").toUpperCase();
  const classMap = {
    ACTIVE: "active",
    COMPLETED: "completed",
    PENDING: "pending",
  };
  return classMap[normalized] || "active";
};

const formatDate = (date) => (date ? dayjs(date).format("MM/DD HH:mm") : "-");

const formatCommentDate = (date) =>
  date
    ? dayjs(date).format("YYYY/MM/DD HH:mm")
    : t("courseDetailPage.comment.justNow");

const getCommentAuthor = (item) => {
  const userId = Number(item?.userId);
  if (currentUserId.value && userId === currentUserId.value) {
    return t("courseDetailPage.comment.mine");
  }
  return userId
    ? t("courseDetailPage.comment.user", { id: userId })
    : t("courseDetailPage.comment.anonymous");
};

const getCommentInitial = (item) => {
  const author = getCommentAuthor(item);
  return author.charAt(0) || t("courseDetailPage.comment.initial");
};

const canDeleteComment = (item) => {
  if (!auth.isAuthenticated) {
    return false;
  }
  if (auth.hasAnyRole(["ADMIN", "TEACHER"])) {
    return true;
  }
  const userId = Number(item?.userId);
  return currentUserId.value !== null && userId === currentUserId.value;
};

const toggleSection = (id) => {
  selectedSectionId.value = id;
  if (auth.hasRole("STUDENT") && studyToolsOpen.value) {
    activeStudyTool.value = "guided";
  }
  const index = expandedSections.value.indexOf(id);
  if (index >= 0) {
    expandedSections.value.splice(index, 1);
  } else {
    expandedSections.value.push(id);
  }
};

const getResourceIcon = (type) => {
  const icons = {
    VIDEO: Play,
    AUDIO: Headphones,
    IMAGE: ImageIcon,
    LINK: LinkIcon,
  };
  return icons[type] || FileText;
};

const getResourceClass = (type) => `resource-${(type || "doc").toLowerCase()}`;

const getResourceLabel = (type) => {
  const labels = {
    VIDEO: t("courseDetailPage.resourceTypes.video"),
    AUDIO: t("courseDetailPage.resourceTypes.audio"),
    IMAGE: t("courseDetailPage.resourceTypes.image"),
    LINK: t("courseDetailPage.resourceTypes.link"),
    PDF: t("courseDetailPage.resourceTypes.pdf"),
  };
  return labels[type] || t("courseDetailPage.resourceTypes.file");
};

const RESOURCE_TYPE_GROUP_BY_EXTENSION = {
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
  pdf: "PDF",
};

const RESOURCE_TYPE_ALIASES = {
  VIDEO: "VIDEO",
  AUDIO: "AUDIO",
  IMAGE: "IMAGE",
  LINK: "LINK",
  PDF: "PDF",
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

const normalizeResourceType = (resource = {}) => {
  const candidates = [
    resource?.fileName,
    resource?.originalName,
    resource?.name,
    resource?.title,
    resource?.url,
    resource?.link,
  ].filter(Boolean);
  for (const value of candidates) {
    const clean = String(value).split("?")[0].split("#")[0];
    const ext = clean.includes(".")
      ? clean.split(".").pop()?.toLowerCase()
      : "";
    if (RESOURCE_TYPE_GROUP_BY_EXTENSION[ext]) {
      return RESOURCE_TYPE_GROUP_BY_EXTENSION[ext];
    }
  }
  const explicit = String(resource?.type || resource?.resourceType || "PDF")
    .trim()
    .toUpperCase();
  return RESOURCE_TYPE_ALIASES[explicit] || explicit;
};

const getAssignmentClass = (item) => {
  if (item.graded) return "status-graded";
  if (item.submitted) return "status-submitted";
  return "status-pending";
};

const getAssignmentIcon = (item) => {
  if (item.graded) return Check;
  if (item.submitted) return CheckSquare;
  return Clock;
};

const loadEnrollmentStatus = async (targetCourseId, loadId) => {
  if (!isCurrentLoad(loadId)) return;
  if (!auth.hasRole("STUDENT")) {
    isEnrolled.value = false;
    enrollmentLoaded.value = false;
    enrollmentLoading.value = false;
    return;
  }

  enrollmentLoaded.value = false;
  enrollmentError.value = false;
  try {
    const { data } = await http.get(`/enroll/${targetCourseId}/status`, {
      timeout: 8000,
      ...requestConfig(),
    });
    if (!isCurrentLoad(loadId)) {
      return;
    }
    if (typeof data?.data?.enrolled !== "boolean")
      throw new Error("Invalid enrollment status");
    isEnrolled.value = data.data.enrolled;
    enrollmentLoaded.value = true;
  } catch (e) {
    if (!isCurrentLoad(loadId)) {
      return;
    }
    enrollmentError.value = true;
    console.warn("Failed to load enrollment status:", e);
  }
};

const clearProtectedCourse = (status) => {
  activeLoadId++;
  loadController?.abort();
  enrollmentLoading.value = false;
  pageError.value =
    status === 403 ? "permission" : status === 404 ? "missing" : "";
  detailSyncError.value = status !== 403 && status !== 404;
  course.value = {};
  sections.value = [];
  assignments.value = [];
  courseQuizzes.value = [];
  notices.value = [];
  comments.value = [];
  courseStats.value = { enrollCount: null, finishRate: null };
  ratingInfo.value = { average: 0, count: 0, userScore: null };
  ratingScore.value = 0;
  learningPath.value = null;
  progress.value = null;
  knowledgeSearchResults.value = [];
  communityExpanded.value = false;
  knowledgeGraphVisible.value = false;
  if (status === 403 || status === 404) commentDraft.value = "";
  enrollmentLoaded.value = false;
};

const refreshEnrollment = async (targetCourseId, loadId) => {
  detailSyncError.value = false;
  const reads = Promise.allSettled([
    loadEnrollmentStatus(targetCourseId, loadId),
    loadCourseStats(targetCourseId, loadId),
  ]);
  let response;
  try {
    response = await http.get(`/courses/${targetCourseId}`, requestConfig());
  } catch (error) {
    if (!isCurrentLoad(loadId)) return false;
    enrollmentWriteConfirmed.value ||=
      enrollmentLoaded.value && isEnrolled.value;
    clearProtectedCourse(error?.response?.status ?? 500);
    return false;
  }
  await reads;
  if (!isCurrentLoad(loadId)) return false;
  applyCourseDetailPayload(response.data?.data || {}, targetCourseId);
  void loadCourseQuizzes(targetCourseId, loadId);
  return enrollmentLoaded.value;
};

const handleEnrollCourse = async () => {
  const loadId = activeLoadId;
  if (
    !isCurrentLoad(loadId) ||
    !auth.hasRole("STUDENT") ||
    !enrollmentLoaded.value ||
    isEnrolled.value ||
    enrollmentLoading.value
  )
    return;
  const targetCourseId = Number(courseId.value);
  if (!Number.isFinite(targetCourseId) || targetCourseId <= 0) return;
  enrollmentLoading.value = true;
  enrollmentWriteConfirmed.value = false;
  let writeError;
  try {
    try {
      await http.post(`/enroll/${targetCourseId}`, undefined, requestConfig());
      if (isCurrentLoad(loadId)) enrollmentWriteConfirmed.value = true;
    } catch (error) {
      writeError = error;
    }
    if (!isCurrentLoad(loadId)) return;
    const synchronized = await refreshEnrollment(targetCourseId, loadId);
    if (!isCurrentLoad(loadId) || !synchronized) return;
    if (isEnrolled.value)
      notify.success(t("courseDetailPage.messages.enrollSuccess"));
    else if (writeError)
      notify.warning(
        writeError?.response?.data?.msg ||
          t("courseDetailPage.messages.enrollFailed"),
      );
  } finally {
    if (isCurrentLoad(loadId)) enrollmentLoading.value = false;
  }
};

const retrySections = async () => {
  const loadId = activeLoadId,
    targetCourseId = Number(courseId.value);
  localErrors.value.sections = false;
  try {
    const response = await http.get(
      `/courses/${targetCourseId}/sections`,
      requestConfig(),
    );
    if (!isCurrentLoad(loadId)) return;
    sections.value = normalizeSections(response.data?.data || []);
    expandedSections.value = sections.value.length
      ? [sections.value[0].id]
      : [];
  } catch (error) {
    if (!isCurrentLoad(loadId)) return;
    const status = error?.response?.status;
    if (status === 403 || status === 404) clearProtectedCourse(status);
    else localErrors.value.sections = true;
  }
};

const goToLearningPath = () => {
  const resolvedId = Number(courseId.value);
  if (Number.isFinite(resolvedId) && resolvedId > 0) {
    router.push({
      path: "/learning-path",
      query: { courseId: String(resolvedId) },
    });
    return;
  }
  router.push("/learning-path");
};

const openResource = (resource, section = null) => {
  if (section?.id) {
    selectedSectionId.value = Number(section.id);
  }
  if (!resource?.url) {
    return;
  }

  const url = String(resource.url);
  const query = new window.URLSearchParams();
  query.set("from", route.fullPath);
  const resolvedCourseId = Number(resource.courseId ?? course.value?.id);
  const resolvedSectionId = Number(resource.sectionId ?? section?.id);
  const resolvedResourceId = Number(resource.id);
  if (Number.isFinite(resolvedCourseId) && resolvedCourseId > 0) {
    query.set("courseId", String(resolvedCourseId));
  }
  if (Number.isFinite(resolvedSectionId) && resolvedSectionId > 0) {
    query.set("sectionId", String(resolvedSectionId));
  }
  if (Number.isFinite(resolvedResourceId) && resolvedResourceId > 0) {
    query.set("resourceId", String(resolvedResourceId));
  }

  const encodeResourcePath = (relativePath) =>
    String(relativePath || "")
      .replace(/^\/+/, "")
      .split("/")
      .filter(Boolean)
      .map(encodeURIComponent)
      .join("/");

  const openStudyRoute = (relativePath) => {
    const cleaned = String(relativePath || "").replace(/^\/+/, "");
    if (!cleaned) {
      notify.warning(
        t("courseDetailPage.messages.externalResourceUnavailable"),
      );
      return;
    }
    router.push(
      `/resources/${encodeResourcePath(cleaned)}?${query.toString()}`,
    );
  };

  const resolveSameOriginFilesPath = (rawUrl) => {
    try {
      const parsed = new window.URL(rawUrl, window.location.origin);
      if (
        parsed.origin === window.location.origin &&
        parsed.pathname.startsWith("/files/")
      ) {
        return parsed.pathname.replace(/^\/files\//, "");
      }
    } catch (error) {
      console.warn("[CourseDetail] Failed to normalize resource URL", error);
    }
    return "";
  };

  if (url.startsWith("/resources/")) {
    const separator = url.includes("?") ? "&" : "?";
    router.push(`${url}${separator}${query.toString()}`);
    return;
  }

  const sameOriginFilesPath = resolveSameOriginFilesPath(url);
  if (sameOriginFilesPath) {
    openStudyRoute(sameOriginFilesPath);
    return;
  }

  notify.warning(t("courseDetailPage.messages.externalResourceUnavailable"));
};

const normalizeResource = (resource, index) => ({
  ...resource,
  id:
    resource?.id ??
    `${resource?.url || resource?.title || "resource"}-${index}`,
  title:
    resource?.title ||
    resource?.name ||
    t("courseDetailPage.fallbacks.untitledResource"),
  type: normalizeResourceType(resource),
  url: resource?.url || resource?.link || "",
});

const normalizeSections = (rawSections) => {
  if (!Array.isArray(rawSections)) {
    return [];
  }
  return rawSections.map((section, index) => {
    const resourcesRaw =
      section?.resources || section?.resourceList || section?.items || [];
    const resources = Array.isArray(resourcesRaw)
      ? resourcesRaw.map((resource, rIndex) =>
          normalizeResource(resource, rIndex),
        )
      : [];
    return {
      ...section,
      id: section?.id ?? `section-${index + 1}`,
      title:
        section?.title ||
        section?.name ||
        t("courseDetailPage.fallbacks.sectionTitle", { index: index + 1 }),
      resources,
    };
  });
};

const applyCourseDetailPayload = (payload, targetCourseId) => {
  const coursePayload = payload?.course || payload || {};
  const sectionsPayload =
    payload?.sections ||
    payload?.sectionList ||
    payload?.chapterList ||
    coursePayload?.sections ||
    [];

  course.value = {
    ...coursePayload,
    id: coursePayload?.id ?? targetCourseId,
    title:
      coursePayload?.title ||
      coursePayload?.name ||
      t("courseDetailPage.fallbacks.courseTitle", { id: targetCourseId }),
  };
  sections.value = normalizeSections(sectionsPayload);
  progress.value = course.value.progress ?? null;

  const sectionFromQuery = Number(route.query.section);
  if (Number.isFinite(sectionFromQuery) && sectionFromQuery > 0) {
    expandedSections.value = [sectionFromQuery];
  } else {
    expandedSections.value = sections.value.length
      ? [sections.value[0].id]
      : [];
  }
};

const loadSidebarData = async (targetCourseId, loadId) => {
  if (!isCurrentLoad(loadId)) return;
  try {
    const [assignRes, noticesRes] = await Promise.allSettled([
      http.get(
        auth.isStudent ? "/assignments/learning" : "/assignments/teaching",
        {
          ...requestConfig(),
          timeout: 10000,
        },
      ),
      http.get("/notices", { ...requestConfig(), timeout: 10000 }),
    ]);

    if (!isCurrentLoad(loadId)) {
      return;
    }

    localErrors.value.sidebar =
      assignRes.status !== "fulfilled" || noticesRes.status !== "fulfilled";
    if (assignRes.status === "fulfilled") {
      const list = Array.isArray(assignRes.value?.data?.data)
        ? assignRes.value.data.data
        : [];
      assignments.value = list.filter(
        (item) => Number(item?.courseId) === Number(targetCourseId),
      );
    } else {
      assignments.value = [];
    }

    if (noticesRes.status === "fulfilled") {
      notices.value = Array.isArray(noticesRes.value?.data?.data)
        ? noticesRes.value.data.data
        : [];
    } else {
      notices.value = [];
    }
  } catch (e) {
    if (!isCurrentLoad(loadId)) {
      return;
    }
    assignments.value = [];
    notices.value = [];
    localErrors.value.sidebar = true;
    console.warn("Failed to load sidebar data:", e);
  }
};

const loadCourseQuizzes = async (targetCourseId, loadId = activeLoadId) => {
  if (!auth.isAuthenticated || !targetCourseId) {
    courseQuizzes.value = [];
    return;
  }
  try {
    const res = await http.get(`/quizzes/course/${targetCourseId}`, {
      ...requestConfig(),
      timeout: 10000,
    });
    if (!isCurrentLoad(loadId)) return;
    courseQuizzes.value = Array.isArray(res?.data?.data) ? res.data.data : [];
  } catch {
    if (isCurrentLoad(loadId)) {
      courseQuizzes.value = [];
    }
  }
};

const loadComments = async (
  targetCourseId,
  page = 1,
  loadId = activeLoadId,
) => {
  if (!isCurrentLoad(loadId)) return;
  const requestVersion = ++commentsRequestVersion;
  const isCurrentComments = () =>
    isCurrentLoad(loadId) && requestVersion === commentsRequestVersion;
  commentsLoading.value = true;
  localErrors.value.comments = false;
  try {
    const { data } = await http.get(`/courses/${targetCourseId}/comments`, {
      params: {
        page,
        size: commentsPageSize,
      },
      timeout: 10000,
      ...requestConfig(),
    });

    if (!isCurrentComments()) {
      return;
    }

    const payload = data?.data || {};
    comments.value = Array.isArray(payload.items) ? payload.items : [];
    commentsTotal.value = Number(payload.total) || 0;
    commentsPage.value = Number(payload.page) || page;
  } catch (e) {
    if (!isCurrentComments()) {
      return;
    }
    localErrors.value.comments = true;
    comments.value = [];
    commentsTotal.value = 0;
    console.warn("[CourseDetail] comments load failed", e);
  } finally {
    if (isCurrentComments()) {
      commentsLoading.value = false;
    }
  }
};

const loadRating = async (targetCourseId, loadId = activeLoadId) => {
  if (!isCurrentLoad(loadId)) return;
  ratingLoading.value = true;
  localErrors.value.rating = false;
  try {
    const { data } = await http.get(`/courses/${targetCourseId}/rating`, {
      timeout: 8000,
      ...requestConfig(),
    });
    if (!isCurrentLoad(loadId)) {
      return;
    }
    ratingInfo.value = data?.data || { average: 0, count: 0, userScore: null };
    ratingScore.value = Number(ratingInfo.value?.userScore) || 0;
  } catch (e) {
    if (!isCurrentLoad(loadId)) {
      return;
    }
    ratingInfo.value = { average: 0, count: 0, userScore: null };
    ratingScore.value = 0;
    localErrors.value.rating = true;
    console.warn("[CourseDetail] rating load failed", e);
  } finally {
    if (isCurrentLoad(loadId)) {
      ratingLoading.value = false;
    }
  }
};

const loadCourseStats = async (targetCourseId, loadId = activeLoadId) => {
  if (!isCurrentLoad(loadId)) return;
  try {
    const { data } = await http.get(`/api/stats/course/${targetCourseId}`, {
      timeout: 8000,
      ...requestConfig(),
    });
    if (!isCurrentLoad(loadId)) {
      return;
    }
    courseStats.value = data?.data || { enrollCount: null, finishRate: null };
  } catch (e) {
    if (!isCurrentLoad(loadId)) {
      return;
    }
    courseStats.value = {
      enrollCount: course.value?.enrollCount ?? null,
      finishRate: null,
    };
    console.warn("[CourseDetail] stats load failed", e);
  }
};

const handleCommentPageChange = (page) => {
  const targetCourseId = Number(courseId.value);
  if (!Number.isFinite(targetCourseId) || targetCourseId <= 0) {
    return;
  }
  communityExpanded.value = true;
  void loadComments(targetCourseId, page, activeLoadId);
};

const submitComment = async () => {
  const loadId = activeLoadId;
  if (!isCurrentLoad(loadId) || commentSubmitting.value) return;
  const targetCourseId = Number(courseId.value);
  const content = String(commentDraft.value || "").trim();
  if (!content) {
    notify.warning(t("courseDetailPage.messages.commentEmpty"));
    return;
  }
  if (!Number.isFinite(targetCourseId) || targetCourseId <= 0) {
    return;
  }

  commentSubmitting.value = true;
  try {
    await http.post(
      `/courses/${targetCourseId}/comments`,
      { content },
      requestConfig(),
    );
    if (!isCurrentLoad(loadId)) return;
    if (commentDraft.value.trim() === content) commentDraft.value = "";
    communityExpanded.value = true;
    notify.success(t("courseDetailPage.messages.commentSuccess"));
    await loadComments(targetCourseId, 1, loadId);
  } catch (e) {
    if (!isCurrentLoad(loadId)) return;
    notify.warning(
      e?.response?.data?.msg || t("courseDetailPage.messages.commentFailed"),
    );
  } finally {
    if (isCurrentLoad(loadId)) commentSubmitting.value = false;
  }
};

const removeComment = async (item) => {
  const loadId = activeLoadId;
  if (!isCurrentLoad(loadId)) return;
  const targetCourseId = Number(courseId.value);
  const commentId = Number(item?.id);
  if (
    !Number.isFinite(targetCourseId) ||
    targetCourseId <= 0 ||
    !Number.isFinite(commentId) ||
    commentId <= 0
  ) {
    return;
  }
  const confirmed = await confirmAction(
    t("courseDetailPage.community.confirmDelete"),
  );
  if (!confirmed || !isCurrentLoad(loadId)) {
    return;
  }

  try {
    await http.delete(
      `/courses/${targetCourseId}/comments/${commentId}`,
      requestConfig(),
    );
    if (!isCurrentLoad(loadId)) return;
    notify.success(t("courseDetailPage.messages.commentDeleteSuccess"));
    const fallbackPage =
      comments.value.length === 1 && commentsPage.value > 1
        ? commentsPage.value - 1
        : commentsPage.value;
    await loadComments(targetCourseId, fallbackPage, loadId);
  } catch (e) {
    if (!isCurrentLoad(loadId)) return;
    notify.warning(
      e?.response?.data?.msg ||
        t("courseDetailPage.messages.commentDeleteFailed"),
    );
  }
};

const submitRating = async () => {
  const loadId = activeLoadId;
  if (!isCurrentLoad(loadId) || ratingSubmitting.value) return;
  const targetCourseId = Number(courseId.value);
  if (!Number.isFinite(targetCourseId) || targetCourseId <= 0) {
    return;
  }
  if (!ratingScore.value) {
    notify.warning(t("courseDetailPage.messages.ratingEmpty"));
    return;
  }

  ratingSubmitting.value = true;
  try {
    await http.post(
      `/courses/${targetCourseId}/rating`,
      {
        score: ratingScore.value,
      },
      requestConfig(),
    );
    if (!isCurrentLoad(loadId)) return;
    notify.success(t("courseDetailPage.messages.ratingSuccess"));
    await loadRating(targetCourseId, loadId);
  } catch (e) {
    if (!isCurrentLoad(loadId)) return;
    notify.warning(
      e?.response?.data?.msg || t("courseDetailPage.messages.ratingFailed"),
    );
  } finally {
    if (isCurrentLoad(loadId)) ratingSubmitting.value = false;
  }
};

const focusSectionById = async (sectionId, loadId) => {
  if (typeof document === "undefined") {
    return;
  }
  if (!isCurrentLoad(loadId)) {
    return;
  }
  const normalized = Number(sectionId);
  if (!Number.isFinite(normalized) || normalized <= 0) {
    return;
  }
  selectedSectionId.value = normalized;
  if (!expandedSections.value.includes(normalized)) {
    expandedSections.value = [...expandedSections.value, normalized];
  }
  await nextTick();
  if (!isCurrentLoad(loadId)) {
    return;
  }
  const el = document.querySelector(`[data-section-id="${normalized}"]`);
  if (el && typeof el.scrollIntoView === "function") {
    const behavior =
      typeof window !== "undefined" &&
      typeof window.matchMedia === "function" &&
      window.matchMedia("(prefers-reduced-motion: reduce)").matches
        ? "auto"
        : "smooth";
    el.scrollIntoView({ behavior, block: "start" });
  }
};

const focusSectionFromQuery = async (loadId) => {
  const sectionId = Number(route.query.section);
  if (!Number.isFinite(sectionId) || sectionId <= 0) {
    return;
  }
  await focusSectionById(sectionId, loadId);
};

const activateGuidedLearning = async (sectionId) => {
  const normalized = Number(sectionId);
  if (!Number.isFinite(normalized) || normalized <= 0) {
    return;
  }
  studyToolsOpen.value = true;
  activeStudyTool.value = "guided";
  selectedSectionId.value = normalized;
  await focusSectionById(normalized, activeLoadId);
  guidedLearningVisible.value = true;
};

const loadLearningPathData = async (targetCourseId, loadId) => {
  if (!isCurrentLoad(loadId)) return;
  if (!auth.hasRole("STUDENT")) {
    learningPath.value = null;
    learningPathLoading.value = false;
    return;
  }
  learningPathLoading.value = true;
  try {
    const { data } = await http.get(
      `/learning-paths/course/${targetCourseId}`,
      { ...requestConfig(), timeout: 10000 },
    );
    if (!isCurrentLoad(loadId)) {
      return;
    }
    learningPath.value = data?.data || null;
  } catch (e) {
    if (!isCurrentLoad(loadId)) {
      return;
    }
    learningPath.value = null;
    console.warn("Failed to load learning path:", e);
  } finally {
    if (isCurrentLoad(loadId)) {
      learningPathLoading.value = false;
    }
  }
};

const setLearningPathProgress = async (sectionId, status, options = {}) => {
  const loadId = activeLoadId;
  if (!isCurrentLoad(loadId)) return false;
  const { silent = false } = options;
  const pathId = learningPath.value?.id;
  if (!pathId) {
    if (!silent) {
      goToLearningPath();
    }
    return false;
  }
  try {
    await http.put(
      `/learning-paths/${pathId}/progress`,
      {
        sectionId,
        status,
      },
      { ...requestConfig(), timeout: 8000 },
    );
    return isCurrentLoad(loadId);
  } catch (e) {
    if (!isCurrentLoad(loadId)) return false;
    console.warn("Failed to update learning path progress:", e);
    if (!silent) {
      notify.warning(
        e?.response?.data?.msg ||
          t("courseDetailPage.messages.learningPathUpdateFailed"),
      );
    }
    return false;
  }
};

const startNextPathNode = async () => {
  const loadId = activeLoadId;
  if (!isCurrentLoad(loadId)) return;
  const targetCourseId = Number(courseId.value);
  const node = nextPathNode.value;
  if (!node) {
    goToLearningPath();
    return;
  }
  const sectionId = Number(node.id);
  if (!Number.isFinite(sectionId) || sectionId <= 0) {
    goToLearningPath();
    return;
  }

  if (node.status === "pending") {
    void setLearningPathProgress(sectionId, "IN_PROGRESS", {
      silent: true,
    }).then(async (ok) => {
      if (ok && isCurrentLoad(loadId)) {
        await loadLearningPathData(targetCourseId, loadId);
      }
    });
  }

  await focusSectionById(sectionId, loadId);
  if (!isCurrentLoad(loadId)) return;
  const section =
    sections.value.find((item) => Number(item?.id) === sectionId) || null;
  if (section?.resources?.length) {
    openResource(section.resources[0], section);
    return;
  }
  notify.info(t("courseDetailPage.messages.sectionNoResource"));
};

const markNextPathNodeMastered = async () => {
  const loadId = activeLoadId;
  if (!isCurrentLoad(loadId) || learningPathUpdating.value) return;
  const targetCourseId = Number(courseId.value);
  const node = nextPathNode.value;
  const pathId = learningPath.value?.id;
  if (!node || !pathId) {
    goToLearningPath();
    return;
  }
  const sectionId = Number(node.id);
  if (!Number.isFinite(sectionId) || sectionId <= 0) {
    goToLearningPath();
    return;
  }
  learningPathUpdating.value = true;
  try {
    await http.put(
      `/learning-paths/${pathId}/progress`,
      {
        sectionId,
        status: "COMPLETED",
      },
      { ...requestConfig(), timeout: 8000 },
    );
    if (!isCurrentLoad(loadId)) return;
    notify.success(t("courseDetailPage.messages.learningPathUpdated"));
    await loadLearningPathData(targetCourseId, loadId);
  } catch (e) {
    if (!isCurrentLoad(loadId)) return;
    console.warn("Failed to mark learning path node mastered:", e);
    notify.warning(
      e?.response?.data?.msg ||
        t("courseDetailPage.messages.learningPathUpdateFailed"),
    );
  } finally {
    if (isCurrentLoad(loadId)) learningPathUpdating.value = false;
  }
};

let loadedDraftScope = "";

const loadCourse = async () => {
  const nextDraftScope = `${accountScope.value}:${courseId.value}`;
  if (nextDraftScope !== loadedDraftScope) commentDraft.value = "";
  loadedDraftScope = nextDraftScope;
  const loadId = ++activeLoadId;
  loadController?.abort();
  loadController = new globalThis.AbortController();
  commentSubmitting.value = false;
  ratingSubmitting.value = false;
  commentsLoading.value = false;
  ratingLoading.value = false;
  enrollmentLoading.value = false;
  learningPathLoading.value = false;
  learningPathUpdating.value = false;
  knowledgeSearchLoading.value = false;

  course.value = {};
  sections.value = [];
  expandedSections.value = [];
  progress.value = null;
  ratingInfo.value = { average: 0, count: 0, userScore: null };
  ratingScore.value = 0;
  const targetCourseId = Number(courseId.value);
  if (
    !accountScope.value ||
    !Number.isFinite(targetCourseId) ||
    targetCourseId <= 0
  ) {
    course.value = {};
    sections.value = [];
    assignments.value = [];
    notices.value = [];
    progress.value = null;
    expandedSections.value = [];
    courseStats.value = { enrollCount: null, finishRate: null };
    comments.value = [];
    commentsTotal.value = 0;
    commentsPage.value = 1;
    commentDraft.value = "";
    communityExpanded.value = false;
    ratingInfo.value = { average: 0, count: 0, userScore: null };
    ratingScore.value = 0;
    learningPath.value = null;
    learningPathLoading.value = false;
    learningPathUpdating.value = false;
    knowledgeGraphVisible.value = false;
    knowledgeSearchQuery.value = "";
    knowledgeSearchResults.value = [];
    knowledgeSearchLoading.value = false;
    knowledgeSearchState.value = "idle";
    isEnrolled.value = false;
    enrollmentLoaded.value = false;
    enrollmentLoading.value = false;
    loading.value = false;
    return;
  }

  loading.value = true;
  pageError.value = "";
  detailSyncError.value = false;
  localErrors.value = {};
  commentsRequestVersion++;
  enrollmentError.value = false;
  assignments.value = [];
  courseQuizzes.value = [];
  notices.value = [];
  courseStats.value = { enrollCount: null, finishRate: null };
  comments.value = [];
  commentsTotal.value = 0;
  commentsPage.value = 1;
  communityExpanded.value = false;
  learningPath.value = null;
  knowledgeGraphVisible.value = false;
  knowledgeSearchQuery.value = "";
  knowledgeSearchResults.value = [];
  knowledgeSearchState.value = "idle";
  isEnrolled.value = false;
  enrollmentLoaded.value = false;

  try {
    const detailRes = await http.get(`/courses/${targetCourseId}`, {
      timeout: 12000,
      ...requestConfig(),
    });
    if (!isCurrentLoad(loadId)) {
      return;
    }
    const payload = detailRes?.data?.data || {};
    applyCourseDetailPayload(payload, targetCourseId);

    if (!sections.value.length) {
      try {
        const sectionFallbackRes = await http.get(
          `/courses/${targetCourseId}/sections`,
          { ...requestConfig(), timeout: 8000 },
        );
        if (isCurrentLoad(loadId)) {
          sections.value = normalizeSections(
            sectionFallbackRes?.data?.data || [],
          );

          const sectionFromQuery = Number(route.query.section);
          if (Number.isFinite(sectionFromQuery) && sectionFromQuery > 0) {
            expandedSections.value = [sectionFromQuery];
          } else {
            expandedSections.value = sections.value.length
              ? [sections.value[0].id]
              : [];
          }
        }
      } catch (fallbackError) {
        if (!isCurrentLoad(loadId)) return;
        localErrors.value.sections = true;
        console.warn("Fallback sections API unavailable:", fallbackError);
      }
    }
    if (!isCurrentLoad(loadId)) return;
    void loadSidebarData(targetCourseId, loadId);
    void loadCourseQuizzes(targetCourseId, loadId);
    void loadCourseStats(targetCourseId, loadId);
    void loadComments(targetCourseId, 1, loadId);
    void loadRating(targetCourseId, loadId);
    void loadLearningPathData(targetCourseId, loadId);
    void loadEnrollmentStatus(targetCourseId, loadId);
    void focusSectionFromQuery(loadId);
  } catch (e) {
    if (!isCurrentLoad(loadId)) {
      return;
    }
    pageError.value =
      e?.response?.status === 403
        ? "permission"
        : e?.response?.status === 404
          ? "missing"
          : "error";
    console.error("Failed to load course detail:", e);
    course.value = {};
    sections.value = [];
    progress.value = null;
    expandedSections.value = [];
    notify.error(
      e?.response?.data?.msg || t("courseDetailPage.messages.loadFailed"),
    );
  } finally {
    if (isCurrentLoad(loadId)) {
      loading.value = false;
    }
  }
};

const allowDiscardDraft = () =>
  !commentDraft.value.trim() ||
  window.confirm(t("courseDetailPage.workspace.discardDraft"));

onBeforeRouteLeave(allowDiscardDraft);

onBeforeRouteUpdate(
  (to, from) => to.params.id === from.params.id || allowDiscardDraft(),
);

watch([courseId, accountScope], loadCourse, { immediate: true, flush: "sync" });

onBeforeUnmount(() => {
  disposed = true;
  activeLoadId++;
  loadController?.abort();
});

  return {
    router,
    auth,
    t,
    courseId,
    resolvedCourseId,
    showStudyTools,
    availableStudyTools,
    loading,
    course,
    sections,
    assignments,
    courseQuizzes,
    notices,
    progress,
    expandedSections,
    isEnrolled,
    enrollmentLoaded,
    enrollmentLoading,
    learningPath,
    learningPathLoading,
    learningPathUpdating,
    studyToolsOpen,
    activeStudyTool,
    knowledgeGraphVisible,
    knowledgeSearchQuery,
    knowledgeSearchLoading,
    knowledgeSearchResults,
    knowledgeSearchState,
    knowledgeGraphRef,
    commentsLoading,
    commentSubmitting,
    comments,
    commentsTotal,
    commentsPage,
    commentsPageSize,
    commentDraft,
    communityExpanded,
    ratingLoading,
    ratingSubmitting,
    ratingScore,
    ratingInfo,
    pageError,
    detailSyncError,
    enrollmentWriteConfirmed,
    localErrors,
    enrollmentError,
    backToCourses,
    guidedLearningVisible,
    selectedSection,
    firstGuidedSection,
    studyToolsHint,
    ratingDisplay,
    ratingHint,
    courseEnrollCount,
    courseFinishRateText,
    podcastPreviewText,
    teacherInfoReady,
    commentDraftLength,
    latestCommunityItem,
    communityToggleLabel,
    latestCommunityExcerpt,
    learningPathReason,
    nextPathNode,
    learningPathProgressColor,
    openKnowledgeGraph,
    getKnowledgeTypeLabel,
    handleKnowledgeSearch,
    focusKnowledgeResult,
    handleKnowledgeJump,
    activeLoadId,
    assignmentLink,
    quizLink,
    heroGradient,
    totalResources,
    goToPodcastStudio,
    getStatusLabel,
    getStatusClass,
    formatDate,
    formatCommentDate,
    getCommentAuthor,
    getCommentInitial,
    canDeleteComment,
    toggleSection,
    getResourceIcon,
    getResourceClass,
    getResourceLabel,
    getAssignmentClass,
    getAssignmentIcon,
    loadEnrollmentStatus,
    handleEnrollCourse,
    retrySections,
    goToLearningPath,
    openResource,
    loadSidebarData,
    loadComments,
    loadRating,
    handleCommentPageChange,
    submitComment,
    removeComment,
    submitRating,
    activateGuidedLearning,
    startNextPathNode,
    markNextPathNodeMastered,
    loadCourse,
  };
}
