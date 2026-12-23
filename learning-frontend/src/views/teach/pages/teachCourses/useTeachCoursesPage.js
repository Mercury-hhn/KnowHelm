import { computed, onMounted, onUnmounted, reactive, ref, watch } from "vue";
import { useI18n } from "vue-i18n";
import { useRouter, onBeforeRouteLeave, onBeforeRouteUpdate } from "vue-router";
import { ElMessage, ElMessageBox } from "element-plus";
import { useAuthStore } from "@/store/auth";
import { confirmAction } from "@/utils/notify";
import { useTeachCourseWorkspace } from "@/hooks/useTeachCourseWorkspace";
import {
  prepareTeachingWrite,
  sendTeachingWrite,
  teachingWriteErrorKey,
} from "@/utils/teachingWrites";

export function useTeachCoursesPage() {
const { t } = useI18n();

const router = useRouter();

const auth = useAuthStore();

let epoch = 0;

let loadVersion = 0;

let dialogVersion = 0;

const current = (version) => active && version === epoch;

const { courses, coursesLoading, loadCourses, saveCourse, removeCourse } =
  useTeachCourseWorkspace();

const showCreateDialog = ref(false);

const editingCourse = ref(null);

const saving = ref(false);

const coverFile = ref(null);

const saveError = ref("");

const saveUnknown = ref(false);

const cloneBusy = ref(false);

const cloneUnknown = ref(false);

let formBaseline = "";

let active = true;

onUnmounted(() => {
  active = false;
  epoch += 1;
});

const loadError = ref(false);

const statusFilter = ref("all");

const searchQuery = ref("");

const currentPage = ref(1);

const pageSize = 10;

const clearFilters = () => {
  searchQuery.value = "";
  statusFilter.value = "all";
  currentPage.value = 1;
};

const courseForm = reactive({
  title: "",
  description: "",
  category: "",
});

const courseGradients = [
  "var(--gradient-card-1)",
  "var(--gradient-card-2)",
  "var(--gradient-card-6)",
  "var(--gradient-card-7)",
];

const activeCourseCount = computed(
  () => courses.value.filter((item) => item.status === "ACTIVE").length,
);

const draftCourseCount = computed(
  () => courses.value.filter((item) => item.status === "DRAFT").length,
);

const completedCourseCount = computed(
  () => courses.value.filter((item) => item.status === "COMPLETED").length,
);

const statusFilters = computed(() => [
  {
    value: "all",
    label: t("common.all"),
    count: courses.value.length,
  },
  {
    value: "ACTIVE",
    label: t("teach.courseManager.status.active"),
    count: activeCourseCount.value,
  },
  {
    value: "DRAFT",
    label: t("teach.courseManager.status.draft"),
    count: draftCourseCount.value,
  },
  {
    value: "COMPLETED",
    label: t("teach.courseManager.status.completed"),
    count: courses.value.filter((item) => item.status === "COMPLETED").length,
  },
]);

const getCourseGradient = (index) =>
  courseGradients[index % courseGradients.length];

const getStatusLabel = (status) =>
  ({
    ACTIVE: t("teach.courseManager.status.active"),
    DRAFT: t("teach.courseManager.status.draft"),
    COMPLETED: t("teach.courseManager.status.completed"),
  })[status] || t("teach.courseManager.status.unknown");

const statusPriority = {
  ACTIVE: 0,
  DRAFT: 1,
  COMPLETED: 2,
};

const displayCourses = computed(() =>
  [
    ...(statusFilter.value === "all"
      ? courses.value
      : courses.value.filter((item) => item.status === statusFilter.value)),
  ]
    .filter((course) => {
      const query = searchQuery.value.trim().toLocaleLowerCase();
      return (
        !query ||
        [course.title, course.description, course.tags, course.category].some(
          (value) =>
            String(value || "")
              .toLocaleLowerCase()
              .includes(query),
        )
      );
    })
    .sort((left, right) => {
      const leftRank = statusPriority[left.status] ?? 3;
      const rightRank = statusPriority[right.status] ?? 3;
      if (leftRank !== rightRank) {
        return leftRank - rightRank;
      }
      return (left.title || "").localeCompare(right.title || "", "zh-Hans-CN");
    }),
);

const pageCount = computed(() =>
  Math.max(1, Math.ceil(displayCourses.value.length / pageSize)),
);

const pagedCourses = computed(() =>
  displayCourses.value.slice(
    (currentPage.value - 1) * pageSize,
    currentPage.value * pageSize,
  ),
);

watch(
  [searchQuery, statusFilter],
  () => {
    currentPage.value = 1;
  },
  { flush: "sync" },
);

watch(
  pageCount,
  (count) => {
    currentPage.value = Math.min(currentPage.value, count);
  },
  { flush: "sync" },
);

const isCompactWorkbench = computed(
  () => pagedCourses.value.length > 0 && pagedCourses.value.length <= 2,
);

const resetCourseForm = () => {
  coverFile.value = null;
  saveError.value = "";
  Object.assign(courseForm, {
    title: "",
    description: "",
    category: "",
  });
  editingCourse.value = null;
};

const loadData = async () => {
  const version = epoch;
  const request = ++loadVersion;
  loadError.value = false;
  try {
    await loadCourses();
  } catch {
    if (current(version) && request === loadVersion) loadError.value = true;
  }
};

const openCourseDialog = (course = null) => {
  if (saving.value) return;
  dialogVersion += 1;
  coverFile.value = null;
  saveError.value = "";
  if (course) {
    editingCourse.value = course;
    Object.assign(courseForm, {
      title: course.title || "",
      description: course.description || "",
      category: course.tags || course.category || "",
    });
  } else {
    resetCourseForm();
  }
  formBaseline = JSON.stringify(courseForm);
  showCreateDialog.value = true;
};

const closeCourseDialog = async (done) => {
  const version = epoch;
  const dialog = dialogVersion;
  if (saving.value) return;
  if (
    (coverFile.value || JSON.stringify(courseForm) !== formBaseline) &&
    !(await confirmAction(t("teach.courseManager.cover.discard")))
  )
    return;
  if (!current(version) || dialog !== dialogVersion || saving.value) return;
  showCreateDialog.value = false;
  resetCourseForm();
  if (typeof done === "function") done();
};

const openSectionsWorkspace = (courseId) => {
  router.push(`/teach/courses/${courseId}/sections`);
};

const openAiWorkspace = (courseId) => {
  router.push(`/teach/courses/${courseId}/assistant`);
};

const handleCommand = async (command, course) => {
  if (command === "edit") {
    openCourseDialog(course);
    return;
  }
  if (command === "sections") {
    openSectionsWorkspace(course.id);
    return;
  }
  if (command === "ai") {
    openAiWorkspace(course.id);
    return;
  }
  if (command === "clone") {
    await cloneCourseAction(course);
    return;
  }
  if (command === "delete") {
    await deleteCourse(course.id);
  }
};

const cloneCourseAction = async (course) => {
  if (cloneBusy.value || cloneUnknown.value) return;
  const version = epoch;
  cloneBusy.value = true;
  try {
    await ElMessageBox.confirm(
      t("teach.courseManager.messages.courseCloneConfirm", {
        title: course.title || t("teach.courseManager.title"),
      }),
      t("teach.courseManager.dropdown.cloneCourse"),
      {
        confirmButtonText: t("teach.courseManager.actions.cloneCourse"),
        cancelButtonText: t("common.cancel"),
        type: "info",
      },
    );
    if (!current(version)) return;
    try {
      const created = await sendTeachingWrite(
        prepareTeachingWrite({
          actorId: auth.profile?.id,
          operation: "COURSE_CLONE",
          payload: { sourceCourseId: course.id },
        }),
      );
      if (!current(version)) return;
      if (!created?.id) throw new Error("Unconfirmed course clone");
      ElMessage.success(
        t("teach.courseManager.messages.courseCloned", {
          title: created.title || course.title,
        }),
      );
      await loadData();
      return current(version) ? created : undefined;
    } catch (error) {
      if (!current(version)) return;
      if (error.confirmedResult) {
        ElMessage.error(t(teachingWriteErrorKey(error)));
        await loadData();
        return current(version) ? error.confirmedResult : undefined;
      }
      if (
        error.writeOutcomeUnknown ||
        (!error.teachingWriteCode && !error?.response) ||
        Number(error.response?.status) >= 500 ||
        Number(error.response?.data?.code) >= 500
      ) {
        cloneUnknown.value = true;
        try {
          await loadCourses();
        } catch {
          /* Unknown creation remains locked. */
        }
      }
      if (current(version))
        ElMessage.error(
          (error.teachingWriteCode ? t(teachingWriteErrorKey(error)) : null) ||
            error?.response?.data?.msg ||
            error?.message ||
            t("teach.courseManager.messages.cloneFailed"),
        );
    }
  } catch {
    /* Confirmation was cancelled. */
  } finally {
    if (current(version)) cloneBusy.value = false;
  }
};

const submitCourse = async () => {
  const version = epoch;
  if (saving.value || saveUnknown.value) return;
  saveError.value = "";
  saving.value = true;
  try {
    const saved = await saveCourse(
      {
        title: courseForm.title,
        description: courseForm.description,
        tags: courseForm.category,
      },
      editingCourse.value,
      coverFile.value,
    );
    if (!saved || !current(version)) {
      return;
    }
    showCreateDialog.value = false;
    resetCourseForm();
    await loadData();
  } catch (error) {
    if (current(version)) {
      if (error?.writeOutcomeUnknown) saveUnknown.value = true;
      saveError.value =
        error?.response?.data?.msg ||
        error?.message ||
        t("teach.courseManager.messages.courseSaveFailed");
    }
  } finally {
    if (current(version)) saving.value = false;
  }
};

const teachingWritesChanged = (records) => {
  const pending = (record) =>
    record.state === "UNCONFIRMED" && (record.attempted || !record.rejection);
  saveUnknown.value = records.some(
    (record) => pending(record) && record.operation !== "COURSE_CLONE",
  );
  cloneUnknown.value = records.some(
    (record) => pending(record) && record.operation === "COURSE_CLONE",
  );
};

const teachingWriteRecovered = async (receipt, record) => {
  if (receipt.state === "UNCONFIRMED") return;
  if (
    showCreateDialog.value &&
    !editingCourse.value &&
    record?.operation !== "COURSE_CLONE" &&
    JSON.stringify({
      title: courseForm.title,
      description: courseForm.description,
      tags: courseForm.category,
    }) === JSON.stringify(record?.payload)
  ) {
    showCreateDialog.value = false;
    resetCourseForm();
  }
  await loadData();
};

const deleteCourse = async (courseId) => {
  const version = epoch;
  const deleted = await removeCourse(courseId);
  if (!deleted || !current(version)) {
    return;
  }
  await loadData();
};

watch(
  [
    () => auth.accountRevision,
    () => auth.profile?.id,
    () => auth.isAuthenticated,
  ],
  () => {
    epoch += 1;
    saveUnknown.value = false;
    cloneBusy.value = false;
    cloneUnknown.value = false;
    dialogVersion += 1;
    showCreateDialog.value = false;
    saving.value = false;
    clearFilters();
    resetCourseForm();
    loadError.value = false;
    if (auth.isAuthenticated) void loadData();
  },
  { flush: "sync" },
);

const allowNavigation = async () => {
  const version = epoch;
  if (saving.value || cloneBusy.value) return false;
  if (
    !(
      showCreateDialog.value &&
      (coverFile.value || JSON.stringify(courseForm) !== formBaseline)
    )
  )
    return true;
  const confirmed = await confirmAction(t("teach.courseManager.cover.discard"));
  return current(version) && confirmed;
};

onBeforeRouteLeave(allowNavigation);

onBeforeRouteUpdate(allowNavigation);

const warnBeforeUnload = (event) => {
  if (
    saving.value ||
    (showCreateDialog.value &&
      (coverFile.value || JSON.stringify(courseForm) !== formBaseline))
  ) {
    event.preventDefault();
    event.returnValue = "";
  }
};

window.addEventListener("beforeunload", warnBeforeUnload);

onUnmounted(() => window.removeEventListener("beforeunload", warnBeforeUnload));

onMounted(() => {
  loadData();
});

  return {
    t,
    router,
    auth,
    epoch,
    loadVersion,
    dialogVersion,
    current,
    courses,
    coursesLoading,
    loadCourses,
    saveCourse,
    removeCourse,
    showCreateDialog,
    editingCourse,
    saving,
    coverFile,
    saveError,
    saveUnknown,
    cloneBusy,
    cloneUnknown,
    formBaseline,
    active,
    loadError,
    statusFilter,
    searchQuery,
    currentPage,
    pageSize,
    clearFilters,
    courseForm,
    courseGradients,
    activeCourseCount,
    draftCourseCount,
    completedCourseCount,
    statusFilters,
    getCourseGradient,
    getStatusLabel,
    statusPriority,
    displayCourses,
    pageCount,
    pagedCourses,
    isCompactWorkbench,
    resetCourseForm,
    loadData,
    openCourseDialog,
    closeCourseDialog,
    openSectionsWorkspace,
    openAiWorkspace,
    handleCommand,
    cloneCourseAction,
    submitCourse,
    teachingWritesChanged,
    teachingWriteRecovered,
    deleteCourse,
    allowNavigation,
    warnBeforeUnload,
  };
}
