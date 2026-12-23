import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import {
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
  useRoute,
  useRouter,
} from "vue-router";
import { useI18n } from "vue-i18n";
import { useAuthStore } from "@/store/auth";
import http from "@/api/http";
import { confirmAction } from "@/utils/notify";

export const LEARNINGPATH_CONTEXT_KEY = Symbol("LearningPathContext");

export function useLearningPath() {
const route = useRoute();

const router = useRouter();

const { t, te } = useI18n();

const auth = useAuthStore();

const courses = ref([]);

const selectedCourse = ref(null);

const courseSelectionVersion = ref(0);

let selectionRequest = 0;

const pathData = ref(null);

const loading = ref(false);

const myPaths = ref([]);

const masteryLoading = ref(false);

const masterySummary = ref(null);

const initLoadError = ref(false);

const pathLoadError = ref(false);

const masteryLoadError = ref(false);

const loadedCourseId = ref(null);

const editMode = ref(false);

const editingNodes = ref([]);

const savingEdit = ref(false);

const courseSections = ref([]);

const nodeToAdd = ref(null);

const preparingEdit = ref(false);

const saveUnknown = ref(false);

const editError = ref("");

const saveNotice = ref("");

const originalNodes = ref("");

const editDirty = computed(
  () =>
    editMode.value &&
    JSON.stringify(editingNodes.value) !== originalNodes.value,
);

let pendingSave = null;

let disposed = false;

let pathRequest = 0;

let editorRequest = 0;

const scopeValid = (scope, courseId) =>
  !disposed && scope === loadScope && Number(selectedCourse.value) === courseId;

const hasDraft = () => editDirty.value || savingEdit.value || saveUnknown.value;

const allowDiscard = async () => {
  if (savingEdit.value) return false;
  if (!hasDraft()) return true;
  return confirmAction(t("learningPathPage.contract.discard"));
};

const protectUnload = (event) => {
  if (!hasDraft()) return;
  event.preventDefault();
  event.returnValue = "";
};

const unwrap = (response) => {
  const body = response?.data;
  if (!body || (body.code != null && ![0, 200].includes(body.code)))
    throw new Error("Invalid response");
  return body.data;
};

const readNodes = (detail, pathId, courseId) => {
  const path = detail?.path;
  if (Number(path?.id) !== pathId || Number(path?.courseId) !== courseId)
    throw new Error("Mismatched path");
  const nodes =
    typeof path.pathData === "string"
      ? JSON.parse(path.pathData)
      : path.pathData;
  if (
    !Array.isArray(nodes) ||
    nodes.some(
      (n) =>
        !n || typeof n !== "object" || !Number.isFinite(n.estimatedMinutes),
    )
  )
    throw new Error("Invalid nodes");
  return nodes;
};

const nodeFields = [
  "sectionId",
  "knowledgePointId",
  "title",
  "type",
  "difficulty",
  "estimatedMinutes",
  "completed",
];

const nodesMatch = (actual, expected) =>
  actual.length === expected.length &&
  actual.every((node, i) =>
    nodeFields.every(
      (key) => (node[key] ?? null) === (expected[i][key] ?? null),
    ),
  );

const resetEdit = () => {
  editorRequest++;
  preparingEdit.value = false;
  editMode.value = false;
  editingNodes.value = [];
  courseSections.value = [];
  nodeToAdd.value = null;
  editError.value = "";
  originalNodes.value = "";
  saveUnknown.value = false;
  pendingSave = null;
};

const loadError = computed(
  () => initLoadError.value || pathLoadError.value || masteryLoadError.value,
);

const sortedNodes = computed(() =>
  Array.isArray(pathData.value?.path) ? pathData.value.path : [],
);

const pathProgressPercent = computed(() => {
  const rawValue = pathData.value?.progressPercent;
  if (rawValue === null || rawValue === undefined || rawValue === "")
    return null;
  const raw = Number(rawValue);
  if (!Number.isFinite(raw) || raw < 0 || raw > 100) return null;
  return raw;
});

const progressColor = computed(() => {
  const progress = pathProgressPercent.value;
  if (progress == null) return "var(--color-secondary)";
  if (progress >= 80) return "var(--color-success)";
  if (progress >= 50) return "var(--color-warning)";
  return "var(--color-primary)";
});

const activePathMeta = computed(
  () =>
    myPaths.value.find(
      (item) => Number(item.courseId) === Number(selectedCourse.value),
    ) || null,
);

const normalizeLocaleKey = (value) =>
  String(value || "")
    .trim()
    .toLowerCase()
    .replace(/[\s-]+/g, "_");

const resolveLocaleLabel = (baseKey, value, fallbackKey) => {
  const normalized = normalizeLocaleKey(value);
  const candidateKey = normalized ? `${baseKey}.${normalized}` : fallbackKey;
  return te(candidateKey) ? t(candidateKey) : t(fallbackKey);
};

const normalizeNodeStatus = (status) => {
  const normalized = String(status || "")
    .trim()
    .toLowerCase();
  if (normalized === "in_progress") return "in-progress";
  if (normalized === "completed") return "mastered";
  if (normalized === "active") return "in-progress";
  return normalized || "pending";
};

const resolveCourseTitle = (courseId) => {
  const course = courses.value.find(
    (item) => Number(item.id) === Number(courseId),
  );
  return (
    course?.title ||
    t("learningPathPage.fallbacks.courseTitle", { id: courseId })
  );
};

const findCoursePathMeta = (courseId) =>
  myPaths.value.find((item) => Number(item.courseId) === Number(courseId)) ||
  null;

const isSelectedCourse = (courseId) =>
  Number(courseId) === Number(selectedCourse.value);

const getCourseOptionStatus = (courseId) => {
  if (isSelectedCourse(courseId)) {
    return t("common.currentCourse");
  }
  return getPathStatusLabel(findCoursePathMeta(courseId)?.status || "PENDING");
};

const getCourseOptionHint = (courseId) =>
  getPathTypeLabel(findCoursePathMeta(courseId)?.pathType || "DEFAULT");

const getTypeLabel = (type) =>
  resolveLocaleLabel(
    "learningPathPage.nodes.types",
    type,
    "learningPathPage.nodes.types.default",
  );

const getPathStatusLabel = (status) =>
  resolveLocaleLabel(
    "learningPathPage.status",
    status,
    "learningPathPage.status.pending",
  );

const getPathTypeLabel = (pathType) =>
  resolveLocaleLabel(
    "learningPathPage.pathTypes",
    pathType,
    "learningPathPage.pathTypes.default",
  );

const getNodeStatusLabel = (status) =>
  resolveLocaleLabel(
    "learningPathPage.status",
    normalizeNodeStatus(status),
    "learningPathPage.status.pending",
  );

const parseNodeMinutes = (node) => {
  const match = String(node?.description || "").match(
    /(\d+)\s*(\u5206\u949f|min)/i,
  );
  return match ? Number(match[1]) : null;
};

const getNodeDurationLabel = (node) => {
  const minutes = parseNodeMinutes(node);
  return minutes != null
    ? t("learningPathPage.nodes.durationValue", { value: minutes })
    : t("learningPathPage.nodes.durationUnknown");
};

const getNodeAccessHint = (node) => {
  const count = Number(node?.prerequisites?.length || 0);
  return count > 0
    ? t("learningPathPage.nodes.prerequisites", { count })
    : t("learningPathPage.nodes.ready");
};

const getNodeActionLabel = (status) => {
  const normalized = normalizeNodeStatus(status);
  if (normalized === "mastered")
    return t("learningPathPage.nodes.actions.review");
  if (normalized === "in-progress")
    return t("learningPathPage.nodes.actions.continue");
  if (normalized === "skipped")
    return t("learningPathPage.nodes.actions.reopen");
  return t("learningPathPage.nodes.actions.start");
};

const activePathType = computed(() =>
  getPathTypeLabel(
    activePathMeta.value?.pathType || pathData.value?.pathType || "DEFAULT",
  ),
);

const activePathStatus = computed(() =>
  getPathStatusLabel(
    activePathMeta.value?.status || pathData.value?.status || "ACTIVE",
  ),
);

const selectedCourseTitle = computed(() =>
  selectedCourse.value
    ? resolveCourseTitle(selectedCourse.value)
    : t("learningPathPage.filters.coursePlaceholder"),
);

const selectedCourseCourseDetailTo = computed(() =>
  selectedCourse.value ? `/course/${selectedCourse.value}` : "/courses",
);

const remainingNodes = computed(() =>
  sortedNodes.value.filter(
    (node) =>
      !["mastered", "skipped"].includes(normalizeNodeStatus(node.status)),
  ),
);

const nextNode = computed(
  () => remainingNodes.value[0] || sortedNodes.value[0] || null,
);

const nextNodeTitle = computed(
  () => nextNode.value?.name || t("learningPathPage.summary.noUpcoming"),
);

const nextNodeHint = computed(
  () =>
    nextNode.value?.description || t("learningPathPage.summary.nextNodeHint"),
);

const remainingMinutes = computed(() => {
  const values = remainingNodes.value.map(parseNodeMinutes);
  return values.some((value) => value == null)
    ? null
    : values.reduce((sum, value) => sum + value, 0);
});

const remainingMinutesLabel = computed(() =>
  remainingMinutes.value != null
    ? t("learningPathPage.summary.remainingMinutesValue", {
        value: remainingMinutes.value,
      })
    : t("learningPathPage.summary.remainingMinutesEmpty"),
);

const highPriorityCount = computed(
  () =>
    sortedNodes.value.filter((node) => Number(node?.importance || 0) >= 3)
      .length,
);

const activePathReason = computed(
  () => pathData.value?.aiReason || t("learningPathPage.summary.defaultHint"),
);

const pathRailItems = computed(() => [
  {
    label: t("learningPathPage.summary.progressLabel"),
    value:
      pathProgressPercent.value == null
        ? t("learningPathPage.summary.progressUnknown")
        : `${pathProgressPercent.value}%`,
    hint: activePathStatus.value,
    tone: "accent",
  },
  {
    label: t("learningPathPage.summary.nextNodeLabel"),
    value: nextNodeTitle.value,
    hint: getNodeDurationLabel(nextNode.value),
    tone: "warning",
  },
  {
    label: t("learningPathPage.summary.remainingTimeLabel"),
    value: remainingMinutesLabel.value,
    hint: activePathType.value,
    tone: "success",
  },
]);

const learningPathCourseHint = computed(() => {
  if (!pathData.value) {
    return activePathReason.value;
  }
  const progressLabel =
    pathProgressPercent.value == null
      ? t("learningPathPage.summary.progressUnknown")
      : `${pathProgressPercent.value}%`;
  return `${t("learningPathPage.summary.progressLabel")} ${progressLabel} · ${nextNodeTitle.value}`;
});

const normalizePathMastery = (source, courseId) => {
  if (source == null) return null;
  if (source.courseId != null && Number(source.courseId) !== courseId)
    throw new Error("Mismatched mastery course");
  const count = (value) =>
    typeof value === "number" && Number.isSafeInteger(value) && value >= 0
      ? value
      : null;
  const total = count(source.totalPoints),
    mastered = count(source.masteredPoints);
  if (total == null && mastered == null) return null;
  if (total != null && mastered != null && mastered > total)
    throw new Error("Invalid mastery counts");
  return {
    totalCount: total,
    masteredCount: mastered,
    pendingCount: total != null && mastered != null ? total - mastered : null,
    masteryPercent:
      total > 0 && mastered != null
        ? Math.round((mastered / total) * 100)
        : null,
    summaryText: t("learningPathPage.contract.masterySource"),
  };
};

const masteryPercentLabel = computed(() => {
  if (masterySummary.value?.masteryPercent != null) {
    return `${masterySummary.value.masteryPercent}%`;
  }
  return t("learningPathPage.mastery.pendingValue");
});

const masteryCountLabel = computed(() => {
  const masteredCount = masterySummary.value?.masteredCount;
  const totalCount = masterySummary.value?.totalCount;

  if (masteredCount != null && totalCount != null) {
    return t("learningPathPage.mastery.countLabel", {
      mastered: masteredCount,
      total: totalCount,
    });
  }
  if (masteredCount != null) {
    return t("learningPathPage.mastery.masteredOnly", {
      mastered: masteredCount,
    });
  }
  return t("learningPathPage.mastery.emptyTitle");
});

const masterySummaryHint = computed(() => {
  if (masterySummary.value?.summaryText) {
    return masterySummary.value.summaryText;
  }
  if (masterySummary.value?.level) {
    return t("learningPathPage.mastery.levelLabel", {
      value: masterySummary.value.level,
    });
  }
  return t("learningPathPage.mastery.availableHint");
});

const masteryMetaItems = computed(() => {
  const items = [];

  if (masterySummary.value?.pendingCount != null) {
    items.push(
      t("learningPathPage.mastery.pendingCount", {
        count: masterySummary.value.pendingCount,
      }),
    );
  }
  if (masterySummary.value?.weakCount != null) {
    items.push(
      t("learningPathPage.mastery.weakCount", {
        count: masterySummary.value.weakCount,
      }),
    );
  }
  if (masterySummary.value?.updatedAt) {
    items.push(
      t("learningPathPage.mastery.updatedAt", {
        value: masterySummary.value.updatedAt,
      }),
    );
  }

  return items;
});

const nextNodeTo = computed(() => {
  if (!selectedCourse.value) {
    return "/learning-path";
  }
  if (!nextNode.value) {
    return {
      path: "/learning-path",
      query: { courseId: String(selectedCourse.value) },
    };
  }
  const sectionId = Number(nextNode.value?.id);
  return {
    path: `/course/${selectedCourse.value}`,
    query:
      Number.isFinite(sectionId) && sectionId > 0
        ? { section: String(sectionId) }
        : {},
  };
});

const goToNode = (node) => {
  if (!selectedCourse.value) {
    return;
  }
  const sectionId = Number(node?.id);
  router.push({
    path: `/course/${selectedCourse.value}`,
    query:
      Number.isFinite(sectionId) && sectionId > 0
        ? { section: String(sectionId) }
        : {},
  });
};

const enterEditMode = async () => {
  if (
    preparingEdit.value ||
    loading.value ||
    pathLoadError.value ||
    !pathData.value?.id
  )
    return;
  const scope = loadScope,
    courseId = Number(selectedCourse.value),
    pathId = Number(pathData.value.id),
    request = ++editorRequest;
  preparingEdit.value = true;
  editError.value = "";
  saveNotice.value = "";
  try {
    const [detail, course] = await Promise.all([
      http.get(`/api/learning-paths/${pathId}`, { silentHttpError: true }),
      http.get(`/api/courses/${courseId}`, { silentHttpError: true }),
    ]);
    if (!scopeValid(scope, courseId) || request !== editorRequest) return;
    const nodes = readNodes(unwrap(detail), pathId, courseId);
    const sections = unwrap(course)?.sections;
    if (!Array.isArray(sections)) throw new Error("Invalid sections");
    editingNodes.value = JSON.parse(JSON.stringify(nodes));
    originalNodes.value = JSON.stringify(editingNodes.value);
    courseSections.value = sections;
    editMode.value = true;
  } catch {
    if (scopeValid(scope, courseId) && request === editorRequest)
      editError.value = t("learningPathPage.contract.editFailed");
  } finally {
    if (scopeValid(scope, courseId) && request === editorRequest)
      preparingEdit.value = false;
  }
};

const cancelEdit = async () => {
  const scope = loadScope,
    courseId = Number(selectedCourse.value);
  if (!(await allowDiscard()) || !scopeValid(scope, courseId)) return;
  resetEdit();
};

const moveNode = (index, delta) => {
  if (savingEdit.value || saveUnknown.value) return;
  const target = index + delta;
  if (target < 0 || target >= editingNodes.value.length) return;
  const arr = [...editingNodes.value];
  [arr[index], arr[target]] = [arr[target], arr[index]];
  editingNodes.value = arr;
};

const removeNode = (index) => {
  if (savingEdit.value || saveUnknown.value) return;
  const arr = [...editingNodes.value];
  arr.splice(index, 1);
  editingNodes.value = arr;
};

const availableSectionsToAdd = computed(() => {
  const usedIds = new Set(
    editingNodes.value.map((n) => Number(n.sectionId)).filter(Boolean),
  );
  return courseSections.value.filter((s) => !usedIds.has(Number(s.id)));
});

const addNode = () => {
  if (savingEdit.value || saveUnknown.value) return;
  const sec = courseSections.value.find((s) => s.id === nodeToAdd.value);
  if (!sec) return;
  editingNodes.value = [
    ...editingNodes.value,
    {
      sectionId: Number(sec.id),
      knowledgePointId: null,
      title:
        sec.title ||
        t("learningPathPage.editor.sectionFallback", { id: sec.id }),
      type: "section",
      difficulty: 3,
      estimatedMinutes: 10,
      completed: false,
    },
  ];
  nodeToAdd.value = null;
};

const verifySave = async (operation) => {
  const response = await http.get(`/api/learning-paths/${operation.pathId}`, {
    silentHttpError: true,
  });
  if (
    !scopeValid(operation.scope, operation.courseId) ||
    pendingSave !== operation
  )
    return false;
  return nodesMatch(
    readNodes(unwrap(response), operation.pathId, operation.courseId),
    operation.nodes,
  );
};

const saveEdit = async () => {
  if (
    savingEdit.value ||
    saveUnknown.value ||
    !editDirty.value ||
    !pathData.value?.id
  )
    return;
  const operation = {
    scope: loadScope,
    courseId: Number(selectedCourse.value),
    pathId: Number(pathData.value.id),
    nodes: JSON.parse(JSON.stringify(editingNodes.value)),
  };
  pendingSave = operation;
  savingEdit.value = true;
  editError.value = "";
  saveNotice.value = "";
  let accepted = false;
  try {
    const response = await http.patch(
      `/api/learning-paths/${operation.pathId}/nodes`,
      { nodes: operation.nodes },
    );
    if (!scopeValid(operation.scope, operation.courseId)) return;
    accepted = true;
    const saved = unwrap(response);
    if (
      Number(saved?.id) !== operation.pathId ||
      !(await verifySave(operation))
    )
      throw new Error("Unconfirmed save");
    if (!scopeValid(operation.scope, operation.courseId)) return;
    resetEdit();
    saveNotice.value = t("learningPathPage.contract.saved");
    await loadPath();
  } catch (error) {
    if (!scopeValid(operation.scope, operation.courseId)) return;
    const statuses = [
      error?.response?.status,
      error?.response?.data?.code,
      error?.code,
    ]
      .map(Number)
      .filter(Number.isFinite);
    const rejected =
      !accepted &&
      !statuses.some((code) => code >= 500) &&
      statuses.some((code) => code >= 400 && code < 500);
    saveUnknown.value = !rejected;
    if (rejected) {
      pendingSave = null;
      editError.value = t("learningPathPage.messages.saveFailed");
    }
  } finally {
    if (scopeValid(operation.scope, operation.courseId))
      savingEdit.value = false;
  }
};

const recoverSave = async () => {
  const operation = pendingSave;
  if (
    !operation ||
    savingEdit.value ||
    !scopeValid(operation.scope, operation.courseId)
  )
    return;
  savingEdit.value = true;
  try {
    if (!(await verifySave(operation))) return;
    resetEdit();
    saveNotice.value = t("learningPathPage.contract.readbackMatched");
    await loadPath();
  } catch {
    /* Retain the uncertain result and draft; never repeat the mutation. */
  } finally {
    if (scopeValid(operation.scope, operation.courseId))
      savingEdit.value = false;
  }
};

const changeCourse = async (courseId) => {
  const scope = loadScope,
    request = ++selectionRequest;
  if (savingEdit.value || preparingEdit.value) return;
  const confirmed = await allowDiscard();
  if (disposed || scope !== loadScope || request !== selectionRequest) return;
  if (!confirmed) {
    courseSelectionVersion.value++;
    return;
  }
  if (!courses.value.some((course) => Number(course.id) === Number(courseId)))
    return;
  resetEdit();
  saveNotice.value = "";
  selectedCourse.value = courseId;
  void loadPath();
};

const selectPath = (path) => changeCourse(path.courseId);

let loadScope = 0;

const loadCourses = async () => {
  if (disposed) return;
  const scope = ++loadScope;
  loading.value = true;
  initLoadError.value = false;
  try {
    const [coursesRes, pathsRes] = await Promise.allSettled([
      http.get("/api/enrollments", { silentHttpError: true }),
      http.get("/api/learning-paths/my", { silentHttpError: true }),
    ]);

    if (disposed || scope !== loadScope) return;

    if (coursesRes.status === "fulfilled") {
      const data = unwrap(coursesRes.value);
      if (!Array.isArray(data)) throw new Error("Invalid courses");
      courses.value = data;
    } else {
      initLoadError.value = true;
      console.warn(
        "[LearningPath] course enrollment load failed",
        coursesRes.reason,
      );
    }

    if (pathsRes.status === "fulfilled") {
      const data = unwrap(pathsRes.value);
      if (!Array.isArray(data)) throw new Error("Invalid paths");
      myPaths.value = data;
    } else {
      initLoadError.value = true;
      console.warn(
        "[LearningPath] saved path list load failed",
        pathsRes.reason,
      );
    }

    if (!courses.value.length) {
      return;
    }

    const preferredId = Number(route.query?.courseId);
    const preferredCourse =
      Number.isFinite(preferredId) && preferredId > 0
        ? courses.value.find((item) => Number(item.id) === preferredId)
        : null;
    const pathPreferredCourse =
      !preferredCourse && myPaths.value.length
        ? courses.value.find((course) =>
            myPaths.value.some(
              (path) => Number(path.courseId) === Number(course.id),
            ),
          )
        : null;

    selectedCourse.value =
      preferredCourse?.id || pathPreferredCourse?.id || courses.value[0].id;
    await loadPath();
  } catch (error) {
    if (disposed || scope !== loadScope) return;
    initLoadError.value = true;
    console.warn("[LearningPath] init fallback rendered", error);
  } finally {
    if (!disposed && scope === loadScope) loading.value = false;
  }
};

const loadPath = async () => {
  const scope = loadScope,
    request = ++pathRequest;
  if (disposed || !selectedCourse.value) {
    return;
  }

  const courseId = Number(selectedCourse.value);
  const canPreserveCurrentData = Number(loadedCourseId.value) === courseId;
  if (!canPreserveCurrentData) {
    pathData.value = null;
    masterySummary.value = null;
  }

  loading.value = true;
  masteryLoading.value = true;
  pathLoadError.value = false;
  masteryLoadError.value = false;

  try {
    const [pathResult, masteryResult] = await Promise.allSettled([
      http.get(`/api/learning-paths/course/${courseId}`, {
        silentHttpError: true,
      }),
      http
        .get(`/api/learn/mastery/course/${courseId}`, { silentHttpError: true })
        .then((response) => normalizePathMastery(unwrap(response), courseId)),
    ]);

    if (!scopeValid(scope, courseId) || request !== pathRequest) {
      return;
    }

    if (pathResult.status === "fulfilled") {
      const data = unwrap(pathResult.value);
      if (
        data != null &&
        (Number(data.courseId) !== courseId || !Array.isArray(data.path))
      )
        throw new Error("Invalid path");
      pathData.value = data;
      loadedCourseId.value = courseId;
    } else {
      pathLoadError.value = true;
      console.warn("[LearningPath] path load failed", pathResult.reason);
    }

    if (masteryResult.status === "fulfilled") {
      masterySummary.value = masteryResult.value;
    } else {
      masteryLoadError.value = true;
      console.warn(
        "[LearningPath] mastery summary load failed",
        masteryResult.reason,
      );
    }
  } catch (error) {
    if (disposed || scope !== loadScope) return;
    pathLoadError.value = true;
    console.warn("[LearningPath] path fallback rendered", error);
  } finally {
    if (scopeValid(scope, courseId) && request === pathRequest) {
      loading.value = false;
      masteryLoading.value = false;
    }
  }
};

const retryLoad = async () => {
  const scope = loadScope;
  if (!(await allowDiscard()) || disposed || scope !== loadScope) return;
  resetEdit();
  if (initLoadError.value) {
    void loadCourses();
    return;
  }
  void loadPath();
};

onMounted(() => {
  window.addEventListener("beforeunload", protectUnload);
  void loadCourses();
});

watch(
  () =>
    `${auth.accountRevision}:${auth.profile?.id ?? auth.profile?.userId ?? ""}:${auth.profile?.role ?? ""}:${Boolean(auth.token)}`,
  (nextScope, previousScope) => {
    if (!previousScope || nextScope === previousScope) return;
    loadScope += 1;
    pathRequest++;
    resetEdit();
    savingEdit.value = false;
    saveNotice.value = "";
    courses.value = [];
    myPaths.value = [];
    selectedCourse.value = null;
    pathData.value = null;
    masterySummary.value = null;
    loadedCourseId.value = null;
    void loadCourses();
  },
  { flush: "sync" },
);

onBeforeRouteLeave(allowDiscard);

onBeforeRouteUpdate(async (to) => {
  if (String(to.query.courseId ?? "") === String(route.query.courseId ?? ""))
    return true;
  const scope = loadScope;
  if (!(await allowDiscard()) || disposed || scope !== loadScope) return false;
  resetEdit();
  return true;
});

watch(
  () => route.query.courseId,
  () => {
    void loadCourses();
  },
);

onUnmounted(() => {
  disposed = true;
  loadScope++;
  pathRequest++;
  resetEdit();
  window.removeEventListener("beforeunload", protectUnload);
});

  return {
    route,
    router,
    t,
    te,
    auth,
    courses,
    selectedCourse,
    courseSelectionVersion,
    selectionRequest,
    pathData,
    loading,
    myPaths,
    masteryLoading,
    masterySummary,
    initLoadError,
    pathLoadError,
    masteryLoadError,
    loadedCourseId,
    editMode,
    editingNodes,
    savingEdit,
    courseSections,
    nodeToAdd,
    preparingEdit,
    saveUnknown,
    editError,
    saveNotice,
    originalNodes,
    editDirty,
    pendingSave,
    disposed,
    pathRequest,
    editorRequest,
    scopeValid,
    hasDraft,
    allowDiscard,
    protectUnload,
    unwrap,
    readNodes,
    nodeFields,
    nodesMatch,
    resetEdit,
    loadError,
    sortedNodes,
    pathProgressPercent,
    progressColor,
    activePathMeta,
    normalizeLocaleKey,
    resolveLocaleLabel,
    normalizeNodeStatus,
    resolveCourseTitle,
    findCoursePathMeta,
    isSelectedCourse,
    getCourseOptionStatus,
    getCourseOptionHint,
    getTypeLabel,
    getPathStatusLabel,
    getPathTypeLabel,
    getNodeStatusLabel,
    parseNodeMinutes,
    getNodeDurationLabel,
    getNodeAccessHint,
    getNodeActionLabel,
    activePathType,
    activePathStatus,
    selectedCourseTitle,
    selectedCourseCourseDetailTo,
    remainingNodes,
    nextNode,
    nextNodeTitle,
    nextNodeHint,
    remainingMinutes,
    remainingMinutesLabel,
    highPriorityCount,
    activePathReason,
    pathRailItems,
    learningPathCourseHint,
    normalizePathMastery,
    masteryPercentLabel,
    masteryCountLabel,
    masterySummaryHint,
    masteryMetaItems,
    nextNodeTo,
    goToNode,
    enterEditMode,
    cancelEdit,
    moveNode,
    removeNode,
    availableSectionsToAdd,
    addNode,
    verifySave,
    saveEdit,
    recoverSave,
    changeCourse,
    selectPath,
    loadScope,
    loadCourses,
    loadPath,
    retryLoad,
  };
}
